package com.example.demo.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mail.javamail.JavaMailSender;

import com.example.demo.chat.ChatDAO;

// 중복 확인: 빈칸·공백은 "사용 가능" 이 아님, 아이디 앞뒤 공백은 빼고 셈 (12/21)
class AvailabilityTest {

	@Test
	void 빈칸과_공백() {
		MemberDAO dao = mock(MemberDAO.class);
		ChatDAO chat = mock(ChatDAO.class);
		when(chat.selectBannedWords()).thenReturn(List.of());
		when(dao.countByLoginId("abcd")).thenReturn(1);
		when(dao.countByLoginId(anyString())).thenAnswer(inv -> "abcd".equals(inv.getArgument(0)) ? 1 : 0);
		MemberService s = new MemberService(dao, chat, mock(JavaMailSender.class), "t@e.com", mock(StringRedisTemplate.class));
		assertThat(s.isLoginIdAvailable("")).isFalse();
		assertThat(s.isLoginIdAvailable("   ")).isFalse();
		assertThat(s.isLoginIdAvailable(" abcd ")).isFalse(); // 이미 있는 abcd 와 같음
		assertThat(s.isLoginIdAvailable("newid")).isTrue();
		assertThat(s.isNicknameAvailable("  ")).isFalse();
		assertThat(s.isEmailAvailable(" ")).isFalse();
	}
}
