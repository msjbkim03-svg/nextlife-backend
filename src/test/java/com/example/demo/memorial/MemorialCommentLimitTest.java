package com.example.demo.memorial;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.demo.TestRedis;
import com.example.demo.chat.ChatDAO;
import com.example.demo.costume.CostumeService;
import com.example.demo.engine.EngineService;
import com.example.demo.result.ResultService;

// 방명록 3초에 한 번 (12/21)
class MemorialCommentLimitTest {

	TestRedis t;
	MemorialDAO dao;
	MemorialService service;

	@BeforeEach
	void setUp() {
		t = new TestRedis();
		dao = mock(MemorialDAO.class);
		ChatDAO chatDAO = mock(ChatDAO.class);
		when(chatDAO.selectBannedWords()).thenReturn(List.of());
		MemorialRoomDTO room = new MemorialRoomDTO();
		room.setPostId(7);
		when(dao.selectRoom(anyInt())).thenReturn(room);
		service = new MemorialService(dao, mock(EngineService.class), mock(ResultService.class),
				mock(CostumeService.class), chatDAO, t.redis);
	}

	@AfterEach
	void tearDown() {
		if (t != null) t.close();
	}

	@Test
	void 같은_회원이_3초_안에_두_번_쓰면_두_번째는_막힌다() throws Exception {
		assertThat(service.comment(1, 42, "잘 봤어요")).isNull();
		assertThat(service.comment(1, 42, "또 써요")).isEqualTo("방명록은 3초에 한 번 남길 수 있어요.");
		assertThat(service.comment(1, 43, "다른 사람은 돼요")).isNull();
		verify(dao, times(2)).insertComment(anyInt(), anyInt(), anyString());
		Thread.sleep(3100);
		assertThat(service.comment(1, 42, "3초 지나면 돼요")).isNull();
	}
}
