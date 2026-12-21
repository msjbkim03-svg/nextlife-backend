package com.example.demo.auth;

import java.util.HashMap;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.commons.JwtUtil;
import com.example.demo.commons.OnlineTracker;
import com.example.demo.member.MemberDAO;
import com.example.demo.member.MemberDTO;
import com.example.demo.report.SanctionService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// Access 토큰이 만료됐을 때 새로 받는 곳 + 로그아웃
// ※ 이 주소들은 Authorization 헤더를 보지 않고 HttpOnly 쿠키(rt)만 봄
//    → WebConfig 에서 LoginValidator·ActiveMemberValidator 대상에서 뺌
@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final RefreshTokenService refresh;
	private final AuthTokens tokens;
	private final JwtUtil jwt;
	private final MemberDAO memberDAO;
	private final OnlineTracker online;
	private final AccessBlacklist blacklist;
	private final SanctionService sanctionService;

	public AuthController(RefreshTokenService refresh, AuthTokens tokens, JwtUtil jwt, MemberDAO memberDAO,
			OnlineTracker online, AccessBlacklist blacklist, SanctionService sanctionService) {
		this.refresh = refresh;
		this.tokens = tokens;
		this.jwt = jwt;
		this.memberDAO = memberDAO;
		this.online = online;
		this.blacklist = blacklist;
		this.sanctionService = sanctionService;
	}

	// POST /api/auth/refresh
	// 1. 쿠키의 Refresh 토큰을 꺼내서 바로 지움 (한 번만 쓸 수 있음)
	// 2. 회원이 아직 ACTIVE 이고 비밀번호가 그대로인지 DB 로 확인
	// 3. 새 Access 토큰 + 새 Refresh 토큰(쿠키) 발급 (최종 만료 시각은 처음 로그인 때 그대로)
	@PostMapping("/refresh")
	public ResponseEntity<Map<String, Object>> refresh(HttpServletRequest request, HttpServletResponse response) {
		String cookie = AuthTokens.readCookie(request);
		RefreshTokenService.Owner owner;
		try {
			owner = refresh.consume(cookie);
			// (12/21) 탭 두 개가 거의 동시에 새로 받음 → 다른 탭이 방금 성공함
			//   쿠키를 지우면 그 탭이 받은 새 쿠키까지 지워져서 409 로만 알림 (화면은 다른 탭이 받은 토큰을 씀)
			if (owner == null && refresh.justRotated(cookie)) {
				return ResponseEntity.status(409).body(Map.of("message", "다른 탭에서 방금 새로 받았어요."));
			}
		} catch (DataAccessException e) {
			// Redis 가 안 됨 → 쿠키는 지우지 않고(아직 살아 있는 토큰) 잠시 뒤 다시 하라고 함 (예전: 500)
			return ResponseEntity.status(503).body(Map.of("message", "잠시 후 다시 시도해 주세요."));
		}
		if (owner == null) {
			return fail(response);
		}

		MemberDTO member = memberDAO.selectById(owner.memberId());
		if (member == null || !"ACTIVE".equals(member.getStatus())) {
			return fail(response);
		}
		// 활동 정지 중이면 새 토큰을 주지 않음 (로그아웃 처리)
		if (sanctionService.playBanUntil(member.getMemberId()) != null) {
			refresh.revokeAll(member.getMemberId());
			return fail(response);
		}
		String pv = JwtUtil.passwordVersion(member.getPassword());
		if (owner.pv() == null || !owner.pv().equals(pv)) {
			// 비밀번호가 바뀌었음 → 다른 기기의 로그인도 모두 끊음
			try {
				refresh.revokeAll(owner.memberId());
			} catch (DataAccessException e) {
				// Redis 가 안 돼도 이 요청은 실패 처리 (남은 토큰도 비밀번호 버전이 달라서 어차피 막힘)
			}
			return fail(response);
		}

		RefreshTokenService.Issued next;
		try {
			next = refresh.issue(owner.memberId(), pv, owner.expiresAt());
		} catch (IllegalArgumentException e) {
			return fail(response); // 마침 최종 만료 시각이 지남
		} catch (DataAccessException e) {
			// (12/21) 새 토큰을 저장하는 순간 Redis 가 안 됨 → 500 대신 503 (화면은 로그인 유지, 다음에 다시 시도)
			return ResponseEntity.status(503).body(Map.of("message", "잠시 후 다시 시도해 주세요."));
		}
		tokens.setCookie(response, next);
		String access = jwt.createToken(String.valueOf(member.getMemberId()), member.getMemberRole(), pv);
		// Map.of 는 값에 null 이 있으면 에러라서 HashMap 사용 (닉네임·역할이 비어 있어도 안전)
		Map<String, Object> body = new HashMap<>();
		body.put("token", access);
		body.put("nickname", member.getNickname());
		body.put("memberRole", member.getMemberRole());
		body.put("loginExpiresAt", next.expiresAt());
		return ResponseEntity.ok(body);
	}

	// POST /api/auth/logout  → 이 브라우저의 Refresh 토큰을 지우고 쿠키도 지움
	// (12/21) 화면이 Authorization 헤더로 지금 Access 토큰도 보내면 → 로그아웃 명단에 적어서 남은 시간 동안 못 쓰게 함
	@PostMapping("/logout")
	public ResponseEntity<Map<String, Object>> logout(HttpServletRequest request, HttpServletResponse response) {
		String auth = request.getHeader("Authorization");
		if (auth != null && auth.startsWith("Bearer ")) {
			blacklist.add(auth.substring(7));
		}
		Integer memberId = jwt.memberIdOfHeader(auth); // 쿠키가 없어도 토큰으로 누군지 알면 오프라인 처리 (12/21)
		try {
			Integer fromCookie = refresh.revoke(AuthTokens.readCookie(request));
			if (fromCookie != null) memberId = fromCookie;
		} catch (DataAccessException e) {
			// Redis 가 안 돼도 화면은 로그아웃 (쿠키는 아래에서 지움)
		}
		if (memberId != null) {
			online.leave(memberId); // 로그아웃하면 바로 오프라인
		}
		tokens.clearCookie(response);
		return ResponseEntity.ok(Map.of("message", "로그아웃했어요."));
	}

	private ResponseEntity<Map<String, Object>> fail(HttpServletResponse response) {
		tokens.clearCookie(response);
		return ResponseEntity.status(401).body(Map.of("message", "로그인이 만료됐어요. 다시 로그인해 주세요."));
	}
}
