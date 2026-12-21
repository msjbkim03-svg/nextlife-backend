package com.example.demo.report;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.auth.RefreshTokenService;
import com.example.demo.member.MemberDAO;
import com.example.demo.member.MemberDTO;

// 회원 정지 (A01 회원 관리 · A05 신고 관리)
// CHAT 채팅 정지: 마을에서 말하기만 막힘 (플레이는 그대로)
// PLAY 활동 정지: 로그인 · 모든 회원 API · 채팅이 막힘 (걸리는 순간 다른 기기 로그인도 끊음)
// 같은 종류를 다시 걸면 예전 정지는 해제하고 새 기간으로 바꿈
@Service
public class SanctionService {

	public static final String CHAT = "CHAT";
	public static final String PLAY = "PLAY";
	private static final Set<Integer> DAYS = Set.of(1, 3, 7, 30);
	private static final int MAX_REASON = 200;

	private final ReportDAO dao;
	private final MemberDAO memberDAO;
	private final RefreshTokenService refresh;

	public SanctionService(ReportDAO dao, MemberDAO memberDAO, RefreshTokenService refresh) {
		this.dao = dao;
		this.memberDAO = memberDAO;
		this.refresh = refresh;
	}

	// 채팅 정지가 끝나는 때 (정지가 아니면 null)
	public String chatBanUntil(int memberId) {
		return dao.selectBanUntil(memberId, CHAT);
	}

	// 활동 정지가 끝나는 때 (정지가 아니면 null)
	public String playBanUntil(int memberId) {
		return dao.selectBanUntil(memberId, PLAY);
	}

	// 안내 문구용: '영구' → "영구 정지", '2026-12-28 14:00' → "2026-12-28 14:00까지"
	public static String untilText(String until) {
		return "영구".equals(until) ? "영구 정지" : until + "까지";
	}

	// ===== 정지 걸기 =====
	// days: 1·3·7·30, 0 이면 영구 / 문제가 있으면 오류 문구, 성공하면 null
	@Transactional
	public String sanction(int memberId, SanctionRequestDTO req, int adminId) {
		String type = req.getType();
		if (!CHAT.equals(type) && !PLAY.equals(type)) return "정지 종류를 골라 주세요.";

		Integer days = req.getDays();
		if (days == null) return "기간을 골라 주세요.";
		if (days == 0) days = null; // 영구
		if (days != null && !DAYS.contains(days)) return "기간은 1일 · 3일 · 7일 · 30일 · 영구 중에서 골라 주세요.";

		String reason = req.getReason() == null ? null : req.getReason().trim();
		if (reason != null && reason.isEmpty()) reason = null;
		if (reason != null && reason.length() > MAX_REASON) return "사유는 " + MAX_REASON + "자까지 쓸 수 있어요.";

		MemberDTO m = memberDAO.selectById(memberId);
		if (m == null) return "없는 회원이에요.";
		if ("ADMIN".equals(m.getMemberRole())) return "관리자 계정은 정지할 수 없어요.";
		if (!"ACTIVE".equals(m.getStatus())) return "탈퇴한 회원은 정지할 수 없어요.";

		dao.releaseBans(memberId, type);

		Map<String, Object> p = new HashMap<>();
		p.put("memberId", memberId);
		p.put("type", type);
		p.put("days", days);
		p.put("reason", reason);
		p.put("adminId", adminId);
		p.put("reportId", req.getReportId());
		dao.insertSanction(p);

		// 신고 목록에서 정지했으면 그 신고는 처리 완료
		if (req.getReportId() != null) {
			dao.updateReportStatus(req.getReportId(), "DONE");
		}

		// 활동 정지는 다른 기기의 Refresh 토큰도 모두 지움 → 30분 Access 토큰은 ActiveMemberValidator 가 바로 막음
		if (PLAY.equals(type)) {
			refresh.revokeAll(memberId);
		}
		return null;
	}

	// ===== 정지 풀기 =====
	@Transactional
	public String release(int memberId, String type) {
		if (!CHAT.equals(type) && !PLAY.equals(type)) return "정지 종류를 골라 주세요.";
		if (dao.releaseBans(memberId, type) == 0) return "지금 걸려 있는 정지가 없어요.";
		return null;
	}
}
