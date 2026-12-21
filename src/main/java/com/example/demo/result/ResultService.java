package com.example.demo.result;

import org.springframework.stereotype.Service;

import com.example.demo.engine.EngineService;
import com.example.demo.engine.RealLifeTable;

@Service
public class ResultService {

	private final ResultDao resultDao;
	private final EngineService engineService;	// 한국 체감 원 배율 (진행 화면과 같은 계산)

	// 생성자 주입: 스프링이 객체를 만들 때 ResultDao, EngineService를 넣어줌
	public ResultService(ResultDao resultDao, EngineService engineService) {
		this.resultDao = resultDao;
		this.engineService = engineService;
	}

	// ================= C18 인생 결과 =================
	// 끝난 인생 1개의 결과를 한 번에 모음 (요약 + 그래프 + 인생 기록 + 퀘스트)
	// 인생이 없으면 null
	public ResultDTO getResult(int lifeId) {
		ResultDTO result = resultDao.selectResult(lifeId);
		if (result == null) {
			return null;
		}
		if (!"ENDED".equals(result.getStatus())) {
			return result;
		}
		result.setYears(resultDao.selectYearLogs(lifeId));		// 능력치 그래프 (LIFE_YEAR_LOG)
		result.setEvents(resultDao.selectEventLogs(lifeId));	// 인생 기록 전체 (LIFE_EVENT_LOG)
		result.setQuests(resultDao.selectQuests(lifeId));		// 퀘스트 달성 여부 (LIFE_QUEST, 비회원은 빈 목록)
		result.setPointEarned(resultDao.selectEarnedPoint(lifeId));	// 받은 포인트 (POINT_HISTORY)
		// 12/11 이 세대 기대수명: 태어난 해 하나가 아니라 살아가는 해마다 그해 생명표로 (실제 생명표가 없는 나라면 null → 화면은 예전 값)
		result.setCohortLe(RealLifeTable.cohortLe(result.getBirthCountry(), result.getGender(), result.getBirthYear()));
		// 평균 소득을 진행 화면처럼 '한국 체감 원'으로 보여 주려고 (세상을 떠난 해 · 나라 기준 배율)
		try {
			int age = result.getDeathAge() == null ? 0 : result.getDeathAge();
			result.setKrwPerUsd(engineService.krwPerUsdOf(result.getCurrentCountry(), result.getBirthYear(), age));
		} catch (RuntimeException e) {
			// 통계가 없으면 화면이 달러로 보여 줌
		}
		return result;
	}
}
