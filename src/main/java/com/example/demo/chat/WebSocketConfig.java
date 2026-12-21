package com.example.demo.chat;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import jakarta.annotation.PreDestroy;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
	
	private ChatSubscribeGuard subscribeGuard;
	// 웹소켓에 붙을 수 있는 화면 주소 = CORS 와 같은 목록 (application.properties 의 app.cors.allowed-origins)
	// (12/18) 예전에는 "*" 라서 아무 사이트나 우리 채팅 서버에 붙을 수 있었음
	private String[] origins;

	// 연결 유지 신호(heartbeat) 보내는 일꾼 (12/19)
	//   예전: 서버가 신호를 안 보냄(heart-beat:0,0) → 마을에서 다들 가만히 있으면 연결 위로 아무것도 안 오감
	//   → 서버 앞 nginx 가 "조용한 연결"로 보고 끊음(기본 60초) → 서버가 나간 걸로 보고 명단에서 빼서
	//     다른 사람 화면에서 캐릭터가 사라졌다가, 3초 뒤 다시 연결되면 나타남
	//   지금: 서버가 조용한 연결에 빈 줄(heartbeat)을 보냄(10~15초마다) → 연결이 조용할 틈이 없어서 안 끊김
	// ※ 스프링 전체가 같이 쓰는 TaskScheduler 빈으로 만들지 않고 여기서만 씀 (팀원 @Scheduled 등에 영향 없게)
	private final ThreadPoolTaskScheduler heartbeatScheduler = new ThreadPoolTaskScheduler();
	
	public WebSocketConfig(ChatSubscribeGuard subscribeGuard,
			@Value("${app.cors.allowed-origins:https://www.nextlife.now,http://localhost:5173}") String[] origins) {
		this.subscribeGuard = subscribeGuard;
		this.origins = origins;
		heartbeatScheduler.setPoolSize(1);
		heartbeatScheduler.setThreadNamePrefix("chat-heartbeat-");
		heartbeatScheduler.setDaemon(true);
		heartbeatScheduler.initialize();
	}

	@PreDestroy
	public void stopHeartbeat() {
		heartbeatScheduler.shutdown();
	}
	
	@Override
	public void registerStompEndpoints(StompEndpointRegistry registry) {
		registry.addEndpoint("/ws").setAllowedOrigins(origins);
	}
	
	@Override
	public void configureMessageBroker(MessageBrokerRegistry registry) {
		// heartbeat {서버가 보내는 간격, 서버가 받기를 기다리는 간격}
		//   보내기 5초: 서버가 5초마다 연결들을 보고, 10초 넘게 조용했던 연결에 빈 줄을 보냄 → 신호 사이 최대 약 15초
		//     (10초로 하면 최대 약 20초 → 화면 stompjs 는 서버 소식이 20초 넘게 없으면 스스로 끊어서 여유가 없음)
		//   받기 0: 화면(stompjs)에게는 신호를 요구 안 함
		//     → 숨은 탭은 브라우저가 타이머를 늦게 돌려서, 요구하면 오히려 서버가 그 연결을 끊을 수 있음
		//   화면의 stompjs 는 기본값(받기 10초)이라 따로 안 고쳐도 서버 신호를 받음
		registry.enableSimpleBroker("/topic", "/queue")
				.setHeartbeatValue(new long[] { 5000, 0 })
				.setTaskScheduler(heartbeatScheduler);
		registry.setApplicationDestinationPrefixes("/app");
	}
	
	// 브라우저가 보내는 STOMP 명령(구독 등)을 문지기가 먼저 봄
	@Override
	public void configureClientInboundChannel(ChannelRegistration registration) {
		registration.interceptors(subscribeGuard);
	}
}
