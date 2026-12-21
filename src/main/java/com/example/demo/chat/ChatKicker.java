package com.example.demo.chat;

import java.util.HashSet;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

// 탈퇴한 회원을 마을에서 바로 내보내기 (12/21)
// 컴퓨터 생각 순서
//   1. 탈퇴(스스로·관리자 강제) 성공
//   2. 그 회원 번호로 마을에 들어와 있는 접속(탭)을 Redis 명단에서 모두 뺌
//   3. 그 나라 사람들에게 새 명단을 방송 → 다른 사람 화면에서 바로 사라짐
//   4. 그 탭이 계속 움직여도(move) 명단에 없어서 방송·온라인 표시가 안 됨
// ※ 마을 정리가 실패해도 탈퇴 자체는 이미 끝났으니 기록만 남김
@Component
public class ChatKicker {

	private static final Logger log = LoggerFactory.getLogger(ChatKicker.class);

	private final ChatPresenceStore store;
	private final ChatService service;
	private final ChatBroadcaster broadcaster;

	public ChatKicker(ChatPresenceStore store, ChatService service, ChatBroadcaster broadcaster) {
		this.store = store;
		this.service = service;
		this.broadcaster = broadcaster;
	}

	public void kickMember(int memberId) {
		try {
			Set<String> countries = new HashSet<>();
			for (String gid : store.ofMember(memberId).keySet()) {
				ChatPlayerDTO removed = store.remove(gid);
				if (removed != null && removed.getCountryCode() != null) countries.add(removed.getCountryCode());
			}
			for (String cc : countries) {
				broadcaster.send("/topic/chat/" + cc + "/players", service.players(cc));
			}
		} catch (RuntimeException e) {
			log.warn("탈퇴한 회원을 마을에서 내보내지 못했어요 (회원 {})", memberId, e);
		}
	}
}
