package com.example.demo.commons;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

// 회원 접속 상태 (A01 회원 관리의 온라인·오프라인 표시용)
// 로그인한 회원이 화면을 보고 있는 동안(30초마다 /api/presence/ping), 로그인할 때, 채팅 마을에서 말하거나 움직이면
// Redis 에 online:{회원번호} 를 90초짜리로 다시 넣음 (다른 API 요청으로는 안 넣음 → 숨은 탭은 90초 뒤 오프라인)
// → 키가 있으면 온라인, 90초 동안 아무 소식이 없으면 키가 저절로 사라져서 오프라인
// → 서버가 여러 대여도 Redis 하나를 같이 보니까 똑같이 보임
@Component
public class OnlineTracker {

	private static final String KEY = "online:";
	private static final Duration TTL = Duration.ofSeconds(90);

	private final StringRedisTemplate redis;

	public OnlineTracker(StringRedisTemplate redis) {
		this.redis = redis;
	}

	public void touch(int memberId) {
		try {
			redis.opsForValue().set(KEY + memberId, "1", TTL);
		} catch (Exception e) {
			// Redis 가 잠깐 안 돼도 원래 요청은 그대로 처리
		}
	}

	public void leave(int memberId) {
		try {
			redis.delete(KEY + memberId);
		} catch (Exception e) {
		}
	}

	public Set<Integer> onlineOf(List<Integer> memberIds) {
		Set<Integer> online = new HashSet<>();
		if (memberIds.isEmpty()) return online;
		try {
			List<String> values = redis.opsForValue().multiGet(memberIds.stream().map(id -> KEY + id).toList());
			for (int i = 0; i < memberIds.size(); i++) {
				if (values != null && values.get(i) != null) online.add(memberIds.get(i));
			}
		} catch (Exception e) {
		}
		return online;
	}
}
