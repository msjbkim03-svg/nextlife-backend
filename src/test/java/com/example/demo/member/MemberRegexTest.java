package com.example.demo.member;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;

import org.junit.jupiter.api.Test;

// 이메일·비밀번호 규칙 (12/21)
class MemberRegexTest {

	private static String re(String name) throws Exception {
		Field f = MemberService.class.getDeclaredField(name);
		f.setAccessible(true);
		return (String) f.get(null);
	}

	@Test
	void 이메일() throws Exception {
		String e = re("EMAIL_RE");
		assertThat("abc@naver.com".matches(e)).isTrue();
		assertThat("a.b+c@mail.my-site.co.kr".matches(e)).isTrue(); // 예전엔 거절
		assertThat("abc@naver..com".matches(e)).isFalse(); // 예전엔 통과
		assertThat("abc@naver.com.".matches(e)).isFalse(); // 예전엔 통과
		assertThat("abc@naver".matches(e)).isFalse();
		assertThat("abc naver.com".matches(e)).isFalse();
	}

	@Test
	void 비밀번호() throws Exception {
		String p = re("PW_RE");
		assertThat("abcd123!".matches(p)).isTrue();
		assertThat("abcd 1234".matches(p)).isFalse(); // 띄어쓰기를 특수문자로 치던 것 (예전엔 통과)
		assertThat("abcd123! ".matches(p)).isFalse();
		assertThat("abcd1234".matches(p)).isFalse();
		assertThat("ab1!".matches(p)).isFalse();
	}
}
