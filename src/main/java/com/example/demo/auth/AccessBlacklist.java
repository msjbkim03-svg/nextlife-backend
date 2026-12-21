package com.example.demo.auth;

import java.util.Date;
import java.util.concurrent.TimeUnit;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import com.example.demo.commons.JwtUtil;

// 로그아웃한 Access 토큰 명단 (12/21)
// Access 토큰은 JWT 라서 로그아웃해도 30분 동안은 그대로 쓸 수 있었음
// → 로그아웃할 때 그 토큰을 Redis 명단에 적어 두고, 문지기(ActiveMemberValidator)·채팅이 명단을 보고 막음
//   auth:bl:{토큰 SHA-256}  → "1"  (TTL = 토큰이 원래 끝나는 시각까지, 끝나면 Redis 가 알아서 지움)
// Redis 가 안 되면 막지 않고 그냥 통과 (사이트가 멈추는 것보다 나음)
@Component
public class AccessBlacklist {

	private static final String KEY = "auth:bl:";

	private final StringRedisTemplate redis;
	private final JwtUtil jwt;

	public AccessBlacklist(StringRedisTemplate redis, JwtUtil jwt) {
		this.redis = redis;
		this.jwt = jwt;
	}

	public void add(String token) {
		if (token == null || token.isEmpty()) return;
		try {
			Date exp = jwt.verifyToken(token).getExpiresAt();
			long left = exp.getTime() - System.currentTimeMillis();
			if (left > 0) {
				redis.opsForValue().set(KEY + RefreshTokenService.hash(token), "1", left, TimeUnit.MILLISECONDS);
			}
		} catch (Exception e) {
			// 가짜·만료 토큰이거나 Redis 가 안 되면 적지 않음
		}
	}

	public boolean contains(String token) {
		if (token == null || token.isEmpty()) return false;
		try {
			return Boolean.TRUE.equals(redis.hasKey(KEY + RefreshTokenService.hash(token)));
		} catch (Exception e) {
			return false;
		}
	}
}
