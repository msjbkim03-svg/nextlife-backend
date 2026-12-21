package com.example.demo.report;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.example.demo.member.MemberDAO;
import com.example.demo.member.MemberDTO;

// R01 플레이 중 신고 (회원 신고 · 버그 신고) + A05 관리자 신고 목록
@Service
public class ReportService {

	// 화면(ReportModal.jsx)의 사유 버튼과 글자까지 똑같아야 함
	public static final List<String> MEMBER_REASONS = List.of("욕설·비하", "도배·광고", "음란·불쾌한 말", "사칭·사기", "기타");
	public static final List<String> BUG_REASONS = List.of("화면이 이상해요", "진행이 멈춰요", "문장·숫자가 이상해요", "기타");

	private static final int DAILY_LIMIT = 10; // 한 사람이 24시간 동안 할 수 있는 신고 수
	private static final int MAX_DETAIL = 200;
	private static final int SIZE = 10; // 관리자 목록 한 페이지

	private final ReportDAO dao;
	private final MemberDAO memberDAO;

	public ReportService(ReportDAO dao, MemberDAO memberDAO) {
		this.dao = dao;
		this.memberDAO = memberDAO;
	}

	// ===== 신고하기 =====
	// 문제가 있으면 오류 문구, 성공하면 null
	public String submit(int reporterId, ReportDTO dto) {
		String type = dto.getReportType();
		if (!"MEMBER".equals(type) && !"BUG".equals(type)) return "신고 종류를 골라 주세요.";

		String detail = dto.getDetail() == null ? "" : dto.getDetail().trim();
		if (detail.length() > MAX_DETAIL) return "내용은 " + MAX_DETAIL + "자까지 쓸 수 있어요.";

		if ("MEMBER".equals(type)) {
			Integer targetId = dto.getTargetId();
			if (targetId == null || targetId <= 0) return "신고할 사람을 골라 주세요.";
			if (targetId == reporterId) return "자기 자신은 신고할 수 없어요.";
			if (!MEMBER_REASONS.contains(dto.getReason())) return "신고 사유를 골라 주세요.";
			if ("기타".equals(dto.getReason()) && detail.isEmpty()) return "기타 사유는 내용을 적어 주세요.";

			MemberDTO target = memberDAO.selectById(targetId);
			if (target == null || !"ACTIVE".equals(target.getStatus())) return "신고할 수 없는 회원이에요.";
			if (dao.countDuplicate(reporterId, targetId) > 0) return "이미 신고한 회원이에요. 관리자가 확인하고 있어요.";
		} else {
			dto.setTargetId(null);
			if (!BUG_REASONS.contains(dto.getReason())) return "어떤 문제인지 골라 주세요.";
			if (detail.length() < 5) return "어떤 상황이었는지 5자 이상 적어 주세요.";
		}

		if (dao.countRecentByReporter(reporterId) >= DAILY_LIMIT) {
			return "오늘은 신고를 더 할 수 없어요. 내일 다시 해 주세요.";
		}

		// 나라 코드는 영문 3자리만 (그 밖은 비워 둠)
		String cc = dto.getCountryCode() == null ? null : dto.getCountryCode().trim().toUpperCase();
		if (cc != null && !cc.matches("[A-Z]{3}")) cc = null;

		dto.setReporterId(reporterId);
		dto.setDetail(detail.isEmpty() ? null : detail);
		dto.setCountryCode(cc);
		dao.insertReport(dto);
		return null;
	}

	// ===== 관리자 신고 목록 =====
	// type: MEMBER / BUG / 그 밖은 전체,  status: WAIT / DONE / REJECT / 그 밖은 전체
	public Map<String, Object> list(String type, String status, int page) {
		if (page < 1) page = 1;
		if (!"MEMBER".equals(type) && !"BUG".equals(type)) type = null;
		if (!"WAIT".equals(status) && !"DONE".equals(status) && !"REJECT".equals(status)) status = null;

		Map<String, Object> cond = new HashMap<>();
		cond.put("type", type);
		cond.put("status", status);
		cond.put("start", (page - 1) * SIZE);
		cond.put("end", page * SIZE);

		Map<String, Object> result = new HashMap<>();
		result.put("total", dao.countReports(cond));
		result.put("page", page);
		result.put("size", SIZE);
		result.put("list", dao.selectReports(cond));
		return result;
	}

	// 대기 중인 신고 → 처리(DONE) · 반려(REJECT)
	public String changeStatus(int reportId, String status) {
		if (!"DONE".equals(status) && !"REJECT".equals(status)) return "처리 상태를 골라 주세요.";
		if (dao.updateReportStatus(reportId, status) == 0) return "이미 처리했거나 없는 신고예요.";
		return null;
	}
}
