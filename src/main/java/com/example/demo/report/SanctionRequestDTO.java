package com.example.demo.report;

// 관리자 정지 요청  { type, days, reason, reportId }
public class SanctionRequestDTO {

	private String type; // CHAT 채팅 정지 / PLAY 활동 정지
	private Integer days; // 1·3·7·30 (0 또는 null 이면 영구)
	private String reason; // 정지 사유 (선택)
	private Integer reportId; // 신고 목록에서 정지할 때 그 신고 번호 (없으면 null)

	public String getType() { return type; }
	public void setType(String type) { this.type = type; }
	public Integer getDays() { return days; }
	public void setDays(Integer days) { this.days = days; }
	public String getReason() { return reason; }
	public void setReason(String reason) { this.reason = reason; }
	public Integer getReportId() { return reportId; }
	public void setReportId(Integer reportId) { this.reportId = reportId; }
}
