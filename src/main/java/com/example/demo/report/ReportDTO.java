package com.example.demo.report;

// R01 신고 한 건 (플레이 중 신고할 때 받는 값 + 관리자 신고 목록 한 줄)
public class ReportDTO {

	private int reportId; // 신고 번호
	private String reportType; // MEMBER / BUG
	private int reporterId; // 신고한 회원
	private Integer targetId; // 신고당한 회원 (버그는 null)
	private String reason; // 사유
	private String detail; // 자세한 내용
	private String countryCode; // 신고한 마을
	private String status; // WAIT / DONE / REJECT
	private String createdAt; // 'YYYY-MM-DD HH24:MI'
	private String reporterNick; // 신고한 회원 닉네임 (관리자 목록용)
	private String targetNick; // 신고당한 회원 닉네임
	private String targetRole; // 신고당한 회원 권한
	private String targetStatus; // 신고당한 회원 상태
	private String chatBan; // 신고당한 회원의 채팅 정지 (없으면 null, '영구' 또는 'YYYY-MM-DD HH24:MI')
	private String playBan; // 신고당한 회원의 활동 정지 (형식은 chatBan 과 같음)

	public int getReportId() { return reportId; }
	public void setReportId(int reportId) { this.reportId = reportId; }
	public String getReportType() { return reportType; }
	public void setReportType(String reportType) { this.reportType = reportType; }
	public int getReporterId() { return reporterId; }
	public void setReporterId(int reporterId) { this.reporterId = reporterId; }
	public Integer getTargetId() { return targetId; }
	public void setTargetId(Integer targetId) { this.targetId = targetId; }
	public String getReason() { return reason; }
	public void setReason(String reason) { this.reason = reason; }
	public String getDetail() { return detail; }
	public void setDetail(String detail) { this.detail = detail; }
	public String getCountryCode() { return countryCode; }
	public void setCountryCode(String countryCode) { this.countryCode = countryCode; }
	public String getStatus() { return status; }
	public void setStatus(String status) { this.status = status; }
	public String getCreatedAt() { return createdAt; }
	public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
	public String getReporterNick() { return reporterNick; }
	public void setReporterNick(String reporterNick) { this.reporterNick = reporterNick; }
	public String getTargetNick() { return targetNick; }
	public void setTargetNick(String targetNick) { this.targetNick = targetNick; }
	public String getTargetRole() { return targetRole; }
	public void setTargetRole(String targetRole) { this.targetRole = targetRole; }
	public String getTargetStatus() { return targetStatus; }
	public void setTargetStatus(String targetStatus) { this.targetStatus = targetStatus; }
	public String getChatBan() { return chatBan; }
	public void setChatBan(String chatBan) { this.chatBan = chatBan; }
	public String getPlayBan() { return playBan; }
	public void setPlayBan(String playBan) { this.playBan = playBan; }
}
