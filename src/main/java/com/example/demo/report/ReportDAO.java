package com.example.demo.report;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.stereotype.Repository;

// R01 신고 · 정지 DB 접근 (SQL 은 resources/mappers/report-mapper.xml, namespace "report")
@Repository
public class ReportDAO {

	private final SqlSessionTemplate mybatis;

	public ReportDAO(SqlSessionTemplate mybatis) {
		this.mybatis = mybatis;
	}

	// ===== 신고 =====

	public int insertReport(ReportDTO dto) {
		return mybatis.insert("report.insertReport", dto);
	}

	// 이 회원이 최근 24시간 안에 한 신고 수 (하루 제한)
	public int countRecentByReporter(int reporterId) {
		return mybatis.selectOne("report.countRecentByReporter", reporterId);
	}

	// 같은 사람을 24시간 안에 이미 신고했고 아직 대기 중인지
	public int countDuplicate(int reporterId, int targetId) {
		Map<String, Object> p = new HashMap<>();
		p.put("reporterId", reporterId);
		p.put("targetId", targetId);
		return mybatis.selectOne("report.countDuplicate", p);
	}

	public List<ReportDTO> selectReports(Map<String, Object> cond) {
		return mybatis.selectList("report.selectReports", cond);
	}

	public int countReports(Map<String, Object> cond) {
		return mybatis.selectOne("report.countReports", cond);
	}

	// 대기 중인 신고 → DONE / REJECT (바뀐 줄 수)
	public int updateReportStatus(int reportId, String status) {
		Map<String, Object> p = new HashMap<>();
		p.put("reportId", reportId);
		p.put("status", status);
		return mybatis.update("report.updateReportStatus", p);
	}

	// ===== 정지 =====

	// 지금 걸려 있는 정지가 끝나는 때 (없으면 null, 영구면 '영구', 아니면 'YYYY-MM-DD HH24:MI')
	public String selectBanUntil(int memberId, String type) {
		Map<String, Object> p = new HashMap<>();
		p.put("memberId", memberId);
		p.put("type", type);
		return mybatis.selectOne("report.selectBanUntil", p);
	}

	// 지금 걸려 있는 같은 종류의 정지를 모두 해제 (바뀐 줄 수)
	public int releaseBans(int memberId, String type) {
		Map<String, Object> p = new HashMap<>();
		p.put("memberId", memberId);
		p.put("type", type);
		return mybatis.update("report.releaseBans", p);
	}

	// 새 정지 (p: memberId, type, days(null=영구), reason, adminId, reportId)
	public int insertSanction(Map<String, Object> p) {
		return mybatis.insert("report.insertSanction", p);
	}
}
