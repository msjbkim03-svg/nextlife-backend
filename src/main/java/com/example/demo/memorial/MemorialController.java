package com.example.demo.memorial;

import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.chat.ChatBroadcaster;
import com.example.demo.commons.JwtUtil;

import jakarta.servlet.http.HttpServletRequest;

// open·candle·comments 는 WebConfig 에서 LoginValidator 적용 (로그인 필요)
@RestController
@RequestMapping("/api/memorials")
public class MemorialController {

	private static final Logger log = LoggerFactory.getLogger(MemorialController.class);

	private MemorialService service;
	private JwtUtil jwt;
	private ChatBroadcaster broadcaster; // 꽃 알림을 웹소켓으로 (채팅과 같은 Redis 방송 길)

	public MemorialController(MemorialService service, JwtUtil jwt, ChatBroadcaster broadcaster) {
		this.service = service;
		this.jwt = jwt;
		this.broadcaster = broadcaster;
	}

	// 꽃 남기기/회수가 끝나면 → 이 전시를 보고 있는 모든 사람에게 새 꽃 수를 알림
	//   주소: /topic/memorial/{인생 번호}
	//   내용: { lifeId, tributeCount, action: "give" | "take", giver: 꽃 준 사람 캐릭터 모습 또는 null }
	//   알림이 실패해도 꽃 저장은 이미 끝났으니 응답은 그대로 성공 (로그만 남김)
	private void notifyFlower(int lifeId, int tributeCount, String action, MemorialGiverDTO giver) {
		try {
			Map<String, Object> body = new HashMap<>(); // giver 가 null 일 수 있어서 Map.of 대신 HashMap
			body.put("lifeId", lifeId);
			body.put("tributeCount", tributeCount);
			body.put("action", action);
			body.put("giver", giver);
			broadcaster.send("/topic/memorial/" + lifeId, body);
		} catch (RuntimeException e) {
			log.warn("전시회 꽃 알림 실패 (lifeId={}): {}", lifeId, e.getMessage());
		}
	}

	@GetMapping
	public Map<String, Object> list(@RequestParam(defaultValue = "1") int page,
			@RequestParam(defaultValue = "recent") String sort) {
		return service.list(page, sort);
	}

	// 로그인은 선택: 토큰이 있으면 내 촛불·내 방명록 표시
	@GetMapping("/{lifeId}")
	// view=true: 처음 들어올 때만 조회수 +1 (방명록 쓰고 다시 불러올 때는 안 올림)
	//   + 같은 사람(회원 번호, 비회원은 IP)은 하루에 한 번만, 주인은 안 셈 → 새로고침해도 계속 오르지 않음 (11/30)
	public ResponseEntity<MemorialRoomDTO> room(@PathVariable int lifeId,
			@RequestParam(defaultValue = "false") boolean view,
			@RequestHeader(value = "Authorization", required = false) String auth, HttpServletRequest request) {
		MemorialRoomDTO room = service.room(lifeId, jwt.memberIdOfHeader(auth), view, request.getRemoteAddr());
		if (room == null) {
			return ResponseEntity.notFound().build();
		}
		return ResponseEntity.ok(room);
	}

	// 추모관 영상·사진첩 재료 (엔딩 영상과 같은 재료)  GET /api/memorials/{lifeId}/film
	@GetMapping("/{lifeId}/film")
	public ResponseEntity<Map<String, Object>> film(@PathVariable int lifeId,
			@RequestHeader(value = "Authorization", required = false) String auth) {
		Map<String, Object> film = service.film(lifeId, jwt.memberIdOfHeader(auth));
		if (film == null) {
			return ResponseEntity.notFound().build();
		}
		return ResponseEntity.ok(film);
	}

	@PostMapping("/{lifeId}/open")
	public ResponseEntity<Map<String, Object>> open(@PathVariable int lifeId, @RequestAttribute("memberId") String memberId,
			@RequestBody Map<String, String> body) {
		// 거의 동시에 두 번 눌러도 서비스가 DB UNIQUE(LIFE_ID) 에러를 "이미 열린 추모관이에요." 로 바꿔 줌
		String error = service.open(lifeId, Integer.parseInt(memberId), body.get("message"));
		if (error != null) return ResponseEntity.badRequest().body(Map.of("message", error));
		return ResponseEntity.ok(Map.of("message", "추모관을 열었어요."));
	}

	// 본인 추모관 글 닫기(삭제) — 달린 방명록·촛불 기록도 함께 삭제
	@DeleteMapping("/{lifeId}/open")
	public ResponseEntity<Map<String, Object>> closeRoom(@PathVariable int lifeId, @RequestAttribute("memberId") String memberId) {
		String error = service.closeRoom(lifeId, Integer.parseInt(memberId));
		if (error != null) return ResponseEntity.badRequest().body(Map.of("message", error));
		return ResponseEntity.ok(Map.of("message", "추모관을 닫았어요."));
	}

	@PostMapping("/{lifeId}/candle")
	public ResponseEntity<Map<String, Object>> candle(@PathVariable int lifeId, @RequestAttribute("memberId") String memberId) {
		try {
			String error = service.candle(lifeId, Integer.parseInt(memberId));
			if (error != null) return ResponseEntity.badRequest().body(Map.of("message", error));
		} catch (DuplicateKeyException e) {
			// 거의 동시에 두 번 누름 → DB PK(POST_ID, MEMBER_ID) 가 막아 줌 (저장이 먼저 실패해서 촛불 수 +1 은 실행되지 않음)
			return ResponseEntity.badRequest().body(Map.of("message", "이미 촛불을 켰어요."));
		}
		int count = service.tributeCount(lifeId);
		MemorialGiverDTO giver = service.giverLook(Integer.parseInt(memberId)); // 꽃 준 사람 캐릭터 (없으면 null)
		notifyFlower(lifeId, count, "give", giver);
		Map<String, Object> body = new HashMap<>();
		body.put("tributeCount", count);
		body.put("myCandle", true);
		body.put("giver", giver);
		return ResponseEntity.ok(body);
	}

	@DeleteMapping("/{lifeId}/candle")
	public ResponseEntity<Map<String, Object>> cancelCandle(@PathVariable int lifeId, @RequestAttribute("memberId") String memberId) {
		String error = service.cancelCandle(lifeId, Integer.parseInt(memberId));
		if (error != null) return ResponseEntity.badRequest().body(Map.of("message", error));
		int count = service.tributeCount(lifeId);
		notifyFlower(lifeId, count, "take", null);
		return ResponseEntity.ok(Map.of("tributeCount", count, "myCandle", false));
	}

	@PostMapping("/{lifeId}/comments")
	public ResponseEntity<Map<String, Object>> comment(@PathVariable int lifeId, @RequestAttribute("memberId") String memberId,
			@RequestBody Map<String, String> body) {
		String error = service.comment(lifeId, Integer.parseInt(memberId), body.get("content"));
		if (error != null) return ResponseEntity.badRequest().body(Map.of("message", error));
		return ResponseEntity.ok(Map.of("message", "방명록을 남겼어요."));
	}

	@DeleteMapping("/comments/{commentId}")
	public ResponseEntity<Map<String, Object>> deleteComment(@PathVariable int commentId, @RequestAttribute("memberId") String memberId) {
		if (!service.deleteComment(commentId, Integer.parseInt(memberId))) {
			return ResponseEntity.badRequest().body(Map.of("message", "내가 쓴 방명록만 지울 수 있어요."));
		}
		return ResponseEntity.ok(Map.of("message", "방명록을 지웠어요."));
	}
}
