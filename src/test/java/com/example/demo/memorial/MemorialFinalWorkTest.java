package com.example.demo.memorial;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.demo.chat.ChatDAO;
import com.example.demo.costume.CostumeService;
import com.example.demo.engine.EngineService;
import com.example.demo.result.ResultService;

// 전시 주인이 고르는 마지막 작품 — 열 때 한 번만 (12/21)
class MemorialFinalWorkTest {

	MemorialDAO dao;
	MemorialService service;
	MemorialRoomDTO room;

	@BeforeEach
	void setUp() {
		dao = mock(MemorialDAO.class);
		ChatDAO chatDAO = mock(ChatDAO.class);
		when(chatDAO.selectBannedWords()).thenReturn(List.of());
		room = new MemorialRoomDTO();
		room.setOwnerId(42);
		when(dao.selectRoom(anyInt())).thenReturn(room);
		service = new MemorialService(dao, mock(EngineService.class), mock(ResultService.class),
				mock(CostumeService.class), chatDAO, null);
	}

	@Test
	void 전시를_열_때_고른_번호가_저장된다() {
		assertThat(service.open(1, 42, "어서 오세요", 3)).isNull();
		verify(dao).insertPost(1, 42, "어서 오세요", 3);
	}

	@Test
	void 안_고르면_null_로_저장된다_작별_장면() {
		assertThat(service.open(1, 42, "어서 오세요", null)).isNull();
		verify(dao).insertPost(anyInt(), anyInt(), anyString(), isNull());
	}

	@Test
	void 이상한_번호는_거절한다() {
		assertThat(service.open(1, 42, "어서 오세요", -1)).isEqualTo("가장 빛나는 순간을 다시 골라 주세요.");
		assertThat(service.open(1, 42, "어서 오세요", 200)).isEqualTo("가장 빛나는 순간을 다시 골라 주세요.");
		verify(dao, never()).insertPost(anyInt(), anyInt(), anyString(), any());
	}
}
