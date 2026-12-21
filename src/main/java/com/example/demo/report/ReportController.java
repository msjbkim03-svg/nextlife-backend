package com.example.demo.report;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// R01 플레이 중 신고 (회원만, LoginValidator 는 WebConfig 에서 /api/reports 에 걸어 둠)
@RestController
@RequestMapping("/api/reports")
public class ReportController {

	private final ReportService service;

	public ReportController(ReportService service) {
		this.service = service;
	}

	// 신고하기  POST /api/reports
	// 회원 신고 { reportType: "MEMBER", targetId, reason, detail, countryCode }
	// 버그 신고 { reportType: "BUG", reason, detail, countryCode }
	@PostMapping
	public ResponseEntity<Map<String, Object>> report(@RequestAttribute("memberId") String memberId,
			@RequestBody ReportDTO dto) {
		String error = service.submit(Integer.parseInt(memberId), dto);
		if (error != null) {
			return ResponseEntity.badRequest().body(Map.of("message", error));
		}
		return ResponseEntity.ok(Map.of("message", "신고를 접수했어요. 관리자가 확인할게요."));
	}
}
