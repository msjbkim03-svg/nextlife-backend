package com.example.demo.commons;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 접속 표시용 주소 (화면의 api.js 가 부름)
@RestController
@RequestMapping("/api/presence")
public class PresenceController {

	private final OnlineTracker online;
	private final JwtUtil jwt;

	public PresenceController(OnlineTracker online, JwtUtil jwt) {
		this.online = online;
		this.jwt = jwt;
	}

	// POST /api/presence/ping  화면을 보고 있는 동안 30초마다 (api.js 가 숨은 탭에서는 안 보냄)
	// → 로그인 회원이면 90초짜리 온라인 표시 (12/18 밤: 다른 API 요청으로는 표시 안 함)
	//   메인 화면은 숨은 탭에서도 5초마다 /api/engine/live 를 불러서, 요청마다 표시하면 안 봐도 계속 온라인이었음
	// ※ 탈퇴·비밀번호 바뀐 토큰은 ActiveMemberValidator 가 먼저 401 로 막음, 잘못된 토큰이면 null → 표시 안 함
	@PostMapping("/ping")
	public ResponseEntity<Void> ping(@RequestHeader(value = "Authorization", required = false) String auth) {
		Integer memberId = jwt.memberIdOfHeader(auth);
		if (memberId != null) {
			online.touch(memberId);
		}
		return ResponseEntity.noContent().build();
	}

	// POST /api/presence/offline  창을 닫을 때 sendBeacon 으로 Access 토큰을 본문(글자)에 담아 보냄
	// sendBeacon 은 Authorization 헤더를 못 붙여서 본문으로 받음 → 바로 오프라인
	@PostMapping("/offline")
	public ResponseEntity<Void> offline(@RequestBody(required = false) String token) {
		Integer memberId = jwt.memberIdOf(token == null ? null : token.trim());
		if (memberId != null) {
			online.leave(memberId);
		}
		return ResponseEntity.noContent().build();
	}
}
