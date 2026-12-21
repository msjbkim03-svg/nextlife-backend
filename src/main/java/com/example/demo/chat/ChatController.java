package com.example.demo.chat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.context.event.EventListener;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import com.example.demo.commons.OnlineTracker;

@RestController
@RequestMapping("/api/chat")
public class ChatController {
	
	private ChatService service;
	// 서버가 여러 대여도 같은 나라 사람 모두에게 가도록 Redis 를 거쳐 방송 (ChatBroadcaster)
	// ※ 나에게만 가는 오류 안내(@SendToUser)는 내 연결이 있는 이 서버에서 바로 보냄
	private ChatBroadcaster broadcaster;
	// 마을에서 말하거나 들어오거나 움직이면 여기서 접속 표시 (화면을 보고 있어야 생기는 활동이라 표시해도 됨)
	private ChatPresenceStore store;
	private OnlineTracker online;

	// 움직임(move) 횟수 제한 (12/18) - 연결 하나당 1초에 15번까지만 받음
	//   화면은 걸을 때 0.15초에 한 번(1초에 약 7번) 보내므로 평소엔 안 걸림 → 일부러 마구 보내는 것만 막음
	//   연결(웹소켓)은 늘 같은 서버에 붙어 있으므로 서버 메모리에 셈, 나가면 지움
	private static final int MOVE_PER_SEC = 15;
	private final Map<String, long[]> moveCount = new ConcurrentHashMap<>(); // 연결 id → { 1초 시작 시각, 그동안 받은 수 }
	// 입장(join)·말하기(send) 횟수 제한 (12/21) - 움직임과 같은 방식
	//   join: 화면은 나이·옷이 바뀔 때만 다시 보냄 → 1초 10번이면 평소엔 안 걸림
	//         (제한 전: 1초에 200번 보내면 같은 나라 모두에게 명단이 165번 방송됐음)
	//   send: 3초 제한이 있어서 정상은 3초에 1번 → 1초 2번 넘으면 DB 조회 없이 바로 거절
	//         (제한 전: 3초 제한 검사 전에 DB 를 3번 조회해서, 마구 보내면 DB 가 바빠짐)
	private static final int JOIN_PER_SEC = 10;
	private static final int SEND_PER_SEC = 2;
	private final Map<String, long[]> joinCount = new ConcurrentHashMap<>();
	private final Map<String, long[]> sendCount = new ConcurrentHashMap<>();
	
	public ChatController(ChatService service, ChatBroadcaster broadcaster, ChatPresenceStore store,
			OnlineTracker online) {
		this.service = service;
		this.broadcaster = broadcaster;
		this.store = store;
		this.online = online;
	}
	
	@MessageMapping("/chat/{countryCode}")
	@SendToUser("/queue/chatError")
	public Map<String,String> send(@DestinationVariable String countryCode, @Header("simpSessionId") String sessionId, ChatDTO dto) {
		if (countryCode == null || countryCode.length() != 3) {
			return Map.of("message", "나라를 찾지 못했어요.");
		}
		if (!allowed(sendCount, sessionId, SEND_PER_SEC)) {
			return Map.of("message", "잠시 뒤에 다시 말해 주세요. (3초 제한)");
		}
		// 비회원으로 들어왔다가 로그인했으면 먼저 회원으로 바꾸고, 영향받은 나라의 명단도 새로 보냄
		for (String code : service.upgradeGuest(sessionId, countryCode, dto.getToken())) {
			sendPlayers(code);
		}
		String error = service.send(sessionId, countryCode, dto);
		if(error != null) {
			return Map.of("message", error);
		}
		broadcaster.send("/topic/chat/" + countryCode, dto);
		if (dto.getMemberId() > 0) {
			online.touch(dto.getMemberId()); // 보내기에 성공했으면 서버가 확인한 회원 번호가 들어 있음
		}
		return null;
	}
	
	// 지금 그 나라에서 살고 있는 회원·비회원만 접속자 명단 조회 가능 (ChatSubscribeGuard 와 같은 기준)
	@GetMapping("/{countryCode}/players")
	public ResponseEntity<List<ChatPlayerDTO>> players(@PathVariable String countryCode,
			@RequestParam(required = false) String guestToken,
			@RequestHeader(value = "Authorization", required = false) String auth) {
		String token = (auth != null && auth.startsWith("Bearer ")) ? auth.substring(7) : null;
		if (!service.canListen(countryCode, token, guestToken)) {
			return ResponseEntity.status(403).build();
		}
		return ResponseEntity.ok(service.players(countryCode));
	}

	@MessageMapping("/chat/{countryCode}/join")
	public void join(@DestinationVariable String countryCode, @Header("simpSessionId") String sessionId, ChatPlayerDTO dto) {
		if (countryCode.length() != 3) return;
		if (!allowed(joinCount, sessionId, JOIN_PER_SEC)) return;
		for (String code : service.join(sessionId, countryCode, dto)) {
			sendPlayers(code);
		}
		markOnline(store.load(store.gid(sessionId))); // 화면이 보낸 번호 말고 서버에 저장된 번호로
	}

	@MessageMapping("/chat/{countryCode}/move")
	public void move(@DestinationVariable String countryCode, @Header("simpSessionId") String sessionId, ChatPlayerDTO dto) {
		if (!allowed(moveCount, sessionId, MOVE_PER_SEC)) return;
		ChatService.MoveResult res = service.move(sessionId, countryCode, dto);
		if (res != null) {
			markOnline(res.getPlayer());
			if (res.isPlaceChanged()) {
				// 다른 장소로 이동하면 이전 장소의 대기자가 즉시 당겨지고 새 장소 순번도 반영되도록 명단 브로드캐스트
				sendPlayers(countryCode);
			} else {
				broadcaster.send("/topic/chat/" + countryCode + "/move", res.getPlayer());
			}
		}
	}

	// 인게임 나가기·화면 이동·로그아웃·브라우저 종료 시 캐릭터 즉시 접속 해제 (STOMP)
	@MessageMapping("/chat/{countryCode}/leave")
	public void leaveRoom(@Header("simpSessionId") String sessionId) {
		forget(sessionId);
		String countryCode = service.leave(sessionId);
		if (countryCode != null) {
			sendPlayers(countryCode);
		}
	}

	// 브라우저 닫기·새로고침·로그아웃 시 sendBeacon 으로 캐릭터 즉시 접속 해제 (HTTP)
	@PostMapping("/{countryCode}/leave")
	public void leaveBeacon(@PathVariable String countryCode, @RequestBody(required = false) ChatPlayerDTO dto) {
		if (dto == null || dto.getClientId() == null || dto.getClientId().isEmpty()) return;
		for (String code : service.leaveByClientId(dto.getClientId())) {
			sendPlayers(code);
		}
	}

	@EventListener
	public void leave(SessionDisconnectEvent event) {
		forget(event.getSessionId());
		String countryCode = service.leave(event.getSessionId());
		if (countryCode != null) {
			sendPlayers(countryCode);
		}
	}

	// 이 연결이 지금 1초 안에 limit 번 넘게 보냈으면 false (그 요청은 버림)
	private boolean allowed(Map<String, long[]> counts, String sessionId, int limit) {
		long now = System.currentTimeMillis();
		long[] c = counts.computeIfAbsent(sessionId, k -> new long[] { now, 0 });
		synchronized (c) {
			if (now - c[0] >= 1000) { // 1초 지났으면 다시 셈
				c[0] = now;
				c[1] = 0;
			}
			return ++c[1] <= limit;
		}
	}

	// 연결이 끝나면 횟수 기록도 지움
	private void forget(String sessionId) {
		moveCount.remove(sessionId);
		joinCount.remove(sessionId);
		sendCount.remove(sessionId);
	}

	// 회원이면 접속 표시 (비회원은 번호가 음수라 건너뜀)
	private void markOnline(ChatPlayerDTO p) {
		if (p != null && p.getMemberId() > 0) {
			online.touch(p.getMemberId());
		}
	}

	private void sendPlayers(String countryCode) {
		broadcaster.send("/topic/chat/" + countryCode + "/players", service.players(countryCode));
	}
}
