package com.example.demo.chat;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.stereotype.Component;

// 채팅방 "듣기(구독)"·"보내기(SEND)" 문지기
// → /topic/chat/{나라} (… /players, /move) 는 지금 그 나라에서 살고 있는 사람만 들을 수 있음
// → /topic/memorial/{인생 번호} 는 인생 전시회 꽃 알림이라 누구나 들을 수 있음 (로그인 안 해도 됨)
// → 듣기 허락이 안 되면 null 을 돌려줘서 구독을 조용히 버림 (연결은 그대로)
@Component
public class ChatSubscribeGuard implements ChannelInterceptor {

	private ChatService service;

	public ChatSubscribeGuard(ChatService service) {
		this.service = service;
	}

	@Override
	public Message<?> preSend(Message<?> message, MessageChannel channel) {
		StompHeaderAccessor acc = StompHeaderAccessor.wrap(message);

		// (12/21) 보내기(SEND)는 /app/… 주소만 허락
		//   /topic/… 으로 직접 보내면 서버 검사(로그인·3초·금칙어)를 안 거치고 그 방 사람 모두에게 그대로 퍼짐
		//   → 남의 닉네임으로 가짜 말·가짜 명단·가짜 꽃 알림을 뿌릴 수 있었음
		if (StompCommand.SEND.equals(acc.getCommand())) {
			String sendDest = acc.getDestination();
			return sendDest != null && sendDest.startsWith("/app/") ? message : null;
		}
		if (!StompCommand.SUBSCRIBE.equals(acc.getCommand())) return message;

		String dest = acc.getDestination();
		if (dest == null) return null;

		// 내 안내 우편함(/user/queue/…)은 서버가 내 것으로만 바꿔 주니까 통과
		if (dest.startsWith("/user/")) return message;

		// /queue 를 직접 듣거나, * 로 여러 방을 한꺼번에 들으려 하면 막기
		if (dest.startsWith("/queue") || dest.contains("*")) return null;

		String[] parts = dest.split("/");   // ["", "topic", "chat", "KOR", …]
		String token = acc.getFirstNativeHeader("token");
		String guestToken = acc.getFirstNativeHeader("guestToken");

		// B01 인생 전시회 꽃 알림 /topic/memorial/{인생 번호}: 누구나 (번호가 숫자일 때만)
		if (parts.length == 4 && "topic".equals(parts[1]) && "memorial".equals(parts[2])) {
			return parts[3].matches("\\d{1,10}") ? message : null;
		}

		// C11 AI 서술 알림 /topic/narrate/{인생 번호}: 내 인생일 때만 허락
		if (parts.length == 4 && "topic".equals(parts[1]) && "narrate".equals(parts[2])) {
			return service.canListenNarrate(parts[3], token, guestToken) ? message : null;
		}

		// /topic/chat/{나라}[/players|/move] 만 허락
		if (parts.length < 4 || !"topic".equals(parts[1]) || !"chat".equals(parts[2])) return null;
		return service.canListen(parts[3], token, guestToken) ? message : null;
	}
}
