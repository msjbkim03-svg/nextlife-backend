package com.example.demo.memorial;

// 꽃을 남긴 사람이 지금 진행 중인 인생의 모습 (인생 전시회 꽃밭에 이 캐릭터가 걸어옴)
//   진행 중인 인생이 없으면 이 객체 자체가 null → 화면은 기본 캐릭터
//   hair · top · hat · ride 는 그 인생에 입은 코스튬 · 탈것 코드 (없으면 null → 기본 모습 / 걸어서)
public class MemorialGiverDTO {
	private String gender;
	private Integer age;
	private String hair;
	private String top;
	private String hat;
	private String ride;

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
}
