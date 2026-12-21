package com.example.demo.admin;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.report.SanctionRequestDTO;
import com.example.demo.report.SanctionService;

// A01 관리자 회원 관리
// ※ 로그인 검사(LoginValidator)와 관리자 검사(AdminValidator)는 WebConfig 가 /api/admin/** 에 이미 걸어 둠
//   → 여기까지 왔다면 관리자라는 뜻이라 Controller 에서 따로 확인하지 않음
@RestController
@RequestMapping("/api/admin/members")
public class AdminMemberController {

	private final AdminMemberService service;
	private final SanctionService sanctionService;

	public AdminMemberController(AdminMemberService service, SanctionService sanctionService) {
		this.service = service;
		this.sanctionService = sanctionService;
	}

	// 회원 목록  GET /api/admin/members?keyword=민승&status=ACTIVE&page=1
	@GetMapping
	public Map<String, Object> list(@RequestParam(required = false) String keyword,
			@RequestParam(required = false) String status,
			@RequestParam(defaultValue = "1") int page) {
		return service.list(keyword, status, page);
	}

	// 강제 탈퇴  POST /api/admin/members/{memberId}/withdraw
	@PostMapping("/{memberId}/withdraw")
	public ResponseEntity<Map<String, Object>> withdraw(@PathVariable int memberId) {
		String error = service.withdraw(memberId);
		if (error != null) {
			return ResponseEntity.badRequest().body(Map.of("message", error));
		}
		return ResponseEntity.ok(Map.of("message", "탈퇴 처리했어요."));
	}

	// 정지  POST /api/admin/members/{memberId}/sanction  { type: "CHAT"|"PLAY", days: 1|3|7|30|0(영구), reason, reportId }
	// adminId = 지금 로그인한 관리자 번호 (LoginValidator 가 넣어 둔 값)
	@PostMapping("/{memberId}/sanction")
	public ResponseEntity<Map<String, Object>> sanction(@PathVariable int memberId, @RequestBody SanctionRequestDTO body,
			@RequestAttribute("memberId") String adminId) {
		String error = sanctionService.sanction(memberId, body, Integer.parseInt(adminId));
		if (error != null) {
			return ResponseEntity.badRequest().body(Map.of("message", error));
		}
		return ResponseEntity.ok(Map.of("message", "정지했어요."));
	}

	// 정지 해제  POST /api/admin/members/{memberId}/release  { type: "CHAT"|"PLAY" }
	@PostMapping("/{memberId}/release")
	public ResponseEntity<Map<String, Object>> release(@PathVariable int memberId, @RequestBody Map<String, String> body) {
		String error = sanctionService.release(memberId, body.get("type"));
		if (error != null) {
			return ResponseEntity.badRequest().body(Map.of("message", error));
		}
		return ResponseEntity.ok(Map.of("message", "정지를 풀었어요."));
	}
}
