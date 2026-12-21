package com.example.demo.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;

import com.example.demo.TestRedis;
import com.example.demo.chat.ChatDAO;

// 아이디·비번 찾기 인증번호: 한 IP 에서 1시간에 10번까지 (12/21)
class SendCodeLimitTest {

	TestRedis t;
	MemberService service;

	@BeforeEach
	void setUp() {
		t = new TestRedis();
		service = new MemberService(mock(MemberDAO.class), mock(ChatDAO.class), mock(JavaMailSender.class),
				"test@example.com", t.redis);
	}

	@AfterEach
	void tearDown() {
		if (t != null) t.close();
	}

	private MemberFindDTO find(String email) {
		MemberFindDTO d = new MemberFindDTO();
		d.setPurpose("FIND_ID");
		d.setEmail(email);
		return d;
	}

	@Test
	void 같은_IP_에서_11번째는_막히고_다른_IP_는_된다() {
		for (int i = 1; i <= 10; i++) {
			assertThat(service.sendCode(find("victim" + i + "@naver.com"), "1.2.3.4")).isNull();
		}
		assertThat(service.sendCode(find("victim@naver.com"), "1.2.3.4"))
				.isEqualTo("인증번호를 너무 자주 요청했어요. 1시간 뒤 다시 시도해 주세요.");
		assertThat(service.sendCode(find("victim@naver.com"), "5.6.7.8")).isNull();
		assertThat(t.redis.getExpire("send:ip:1.2.3.4")).isBetween(3500L, 3600L);
	}
}
