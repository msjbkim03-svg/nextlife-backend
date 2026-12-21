package com.example.demo.memorial;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class MemorialCommentDTO {

	private int commentId;
	private int memberId;
	private String nickname;
	private String content;
	private String createdAt;
	private boolean mine;
	// 쓴 사람 캐릭터 모습 (12/21) — 하는 인생 → 마지막 인생, 없으면 null (화면이 기본 캐릭터)
	private String gender;
	private Integer age;
	private String hair;
	private String top;
	private String hat;
	private String ride;

	public int getCommentId() { return commentId; }
	public void setCommentId(int commentId) { this.commentId = commentId; }

	@JsonIgnore
	public int getMemberId() { return memberId; }
	public void setMemberId(int memberId) { this.memberId = memberId; }

	public String getNickname() { return nickname; }
	public void setNickname(String nickname) { this.nickname = nickname; }

	public String getContent() { return content; }
	public void setContent(String content) { this.content = content; }

	public String getCreatedAt() { return createdAt; }
	public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }

	public String getGender() { return gender; }
	public void setGender(String gender) { this.gender = gender; }
	public Integer getAge() { return age; }
	public void setAge(Integer age) { this.age = age; }
	public String getHair() { return hair; }
	public void setHair(String hair) { this.hair = hair; }
	public String getTop() { return top; }
	public void setTop(String top) { this.top = top; }
	public String getHat() { return hat; }
	public void setHat(String hat) { this.hat = hat; }
	public String getRide() { return ride; }
	public void setRide(String ride) { this.ride = ride; }

	public boolean isMine() { return mine; }
	public void setMine(boolean mine) { this.mine = mine; }
}
