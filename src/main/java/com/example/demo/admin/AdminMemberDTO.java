package com.example.demo.admin;

// A01 관리자 회원 관리 - 회원 목록 한 줄
public class AdminMemberDTO {

	private int memberId;
	private String loginId;
	private String nickname;
	private String email;
	private String phone;        // 숫자만 (화면에서 하이픈 붙임)
	private String memberRole;   // USER / ADMIN
	private int point;
	private String status;       // ACTIVE / WITHDRAWN
	private String joinDate;     // SQL 에서 'YYYY-MM-DD' 글자로 바꿔서 받음
	private int lifeCount;       // 끝난 인생 수
	private boolean online;      // 지금 접속 중 (DB 가 아니라 Redis 에서 채움)
	private String chatBan;      // 채팅 정지 끝나는 때 (없으면 null, '영구' 또는 'YYYY-MM-DD HH24:MI')
	private String playBan;      // 활동 정지 끝나는 때 (형식은 chatBan 과 같음)

	public int getMemberId() {
		return memberId;
	}

	public void setMemberId(int memberId) {
		this.memberId = memberId;
	}

	public String getLoginId() {
		return loginId;
	}

	public void setLoginId(String loginId) {
		this.loginId = loginId;
	}

	public String getNickname() {
		return nickname;
	}

	public void setNickname(String nickname) {
		this.nickname = nickname;
	}

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getPhone() {
		return phone;
	}

	public void setPhone(String phone) {
		this.phone = phone;
	}

	public String getMemberRole() {
		return memberRole;
	}

	public void setMemberRole(String memberRole) {
		this.memberRole = memberRole;
	}

	public int getPoint() {
		return point;
	}

	public void setPoint(int point) {
		this.point = point;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public String getJoinDate() {
		return joinDate;
	}

	public void setJoinDate(String joinDate) {
		this.joinDate = joinDate;
	}

	public int getLifeCount() {
		return lifeCount;
	}

	public void setLifeCount(int lifeCount) {
		this.lifeCount = lifeCount;
	}

	public boolean isOnline() {
		return online;
	}

	public void setOnline(boolean online) {
		this.online = online;
	}

	public String getChatBan() {
		return chatBan;
	}

	public void setChatBan(String chatBan) {
		this.chatBan = chatBan;
	}

	public String getPlayBan() {
		return playBan;
	}

	public void setPlayBan(String playBan) {
		this.playBan = playBan;
	}
}
