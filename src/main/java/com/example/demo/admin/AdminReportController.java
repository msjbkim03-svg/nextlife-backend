package com.example.demo.admin;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.report.ReportService;

// A05 관리자 신고 관리 (로그인·관리자 검사는 WebConfig 가 /api/admin/** 에 걸어 둠)
// 정지는 회원 관리와 같은 주소(POST /api/admin/members/{id}/sanction)에 reportId 를 같이 보냄
@RestController
@RequestMapping("/api/admin/reports")
public class AdminReportController {

	private final ReportService service;

	public AdminReportController(ReportService service) {
		this.service = service;
	}

	// 신고 목록  GET /api/admin/reports?type=MEMBER&status=WAIT&page=1
	@GetMapping
	public Map<String, Object> list(@RequestParam(required = false) String type,
			@RequestParam(required = false) String status,
			@RequestParam(defaultValue = "1") int page) {
		return service.list(type, status, page);
	}

	// 처리 · 반려  POST /api/admin/reports/{reportId}/status  { status: "DONE" | "REJECT" }
	@PostMapping("/{reportId}/status")
	public ResponseEntity<Map<String, Object>> status(@PathVariable int reportId, @RequestBody Map<String, String> body) {
		String error = service.changeStatus(reportId, body.get("status"));
		if (error != null) {
			return ResponseEntity.badRequest().body(Map.of("message", error));
		}
		return ResponseEntity.ok(Map.of("message", "처리했어요."));
	}
}
