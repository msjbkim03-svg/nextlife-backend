package com.example.demo.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.messaging.support.MessageBuilder;

// 화면이 /topic 주소로 직접 SEND 하는 것 막기 (12/21)
class ChatSubscribeGuardTest {

	private static Message<byte[]> stomp(StompCommand cmd, String dest) {
		StompHeaderAccessor acc = StompHeaderAccessor.create(cmd);
		acc.setDestination(dest);
		acc.setSessionId("s1");
		acc.setSubscriptionId("sub1");
		acc.setLeaveMutable(true);
		return MessageBuilder.createMessage("{\"nickname\":\"가짜\"}".getBytes(), acc.getMessageHeaders());
	}

	@Test
	void 문지기가_없으면_topic_으로_직접_보낸_가짜_말이_구독자에게_간다() {
		// 서버의 메시지 중계소(SimpleBroker)만 따로 띄움
		ExecutorSubscribableChannel in = new ExecutorSubscribableChannel();
		ExecutorSubscribableChannel out = new ExecutorSubscribableChannel();
		ExecutorSubscribableChannel broker = new ExecutorSubscribableChannel();
		List<Message<?>> delivered = new ArrayList<>();
		out.subscribe(delivered::add);
		SimpleBrokerMessageHandler handler = new SimpleBrokerMessageHandler(in, out, broker, List.of("/topic"));
		handler.start();

		SimpMessageHeaderAccessor con = SimpMessageHeaderAccessor.create(SimpMessageType.CONNECT);
		con.setSessionId("s1");
		handler.handleMessage(MessageBuilder.createMessage(new byte[0], con.getMessageHeaders()));
		handler.handleMessage(stomp(StompCommand.SUBSCRIBE, "/topic/chat/KOR"));
		Message<byte[]> fake = stomp(StompCommand.SEND, "/topic/chat/KOR");
		handler.handleMessage(MessageBuilder.fromMessage(fake)
				.setHeader(SimpMessageHeaderAccessor.MESSAGE_TYPE_HEADER, SimpMessageType.MESSAGE).build());

		// 검사 없이 그대로 퍼짐 = 고치기 전 문제 (CONNECT_ACK 빼고 MESSAGE 만 셈)
		assertThat(delivered).filteredOn(m -> SimpMessageType.MESSAGE.equals(
				SimpMessageHeaderAccessor.getMessageType(m.getHeaders()))).hasSize(1);
	}

	@Test
	void 문지기는_app_이_아닌_곳으로_보내는_SEND_를_버린다() {
		ChatSubscribeGuard guard = new ChatSubscribeGuard(mock(ChatService.class));
		assertThat(guard.preSend(stomp(StompCommand.SEND, "/topic/chat/KOR"), null)).isNull();
		assertThat(guard.preSend(stomp(StompCommand.SEND, "/topic/chat/KOR/players"), null)).isNull();
		assertThat(guard.preSend(stomp(StompCommand.SEND, "/topic/memorial/1"), null)).isNull();
		assertThat(guard.preSend(stomp(StompCommand.SEND, "/queue/chatError"), null)).isNull();
		assertThat(guard.preSend(stomp(StompCommand.SEND, "/user/queue/chatError"), null)).isNull();
		assertThat(guard.preSend(stomp(StompCommand.SEND, null), null)).isNull();
		// 원래 쓰는 길(/app/…)은 그대로
		assertThat(guard.preSend(stomp(StompCommand.SEND, "/app/chat/KOR"), null)).isNotNull();
		assertThat(guard.preSend(stomp(StompCommand.SEND, "/app/chat/KOR/move"), null)).isNotNull();
	}
}
