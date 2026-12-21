package com.example.demo.event;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.example.demo.engine.LifeDTO;
import com.example.demo.event.dto.EventResultDTO;

import jakarta.annotation.PreDestroy;

// C11 이벤트 AI 서술: AI 서술 대상 이벤트의 기본 문구를 Gemini가 그해 상황에 맞게 다시 씀
// 근거 자료(역사 사건 설명)는 이벤트 ID로 서버가 직접 조회해서 전달 (Tool Calling 없이 1번 호출)
@Service
public class NarrateService {

	private static final Logger log = LoggerFactory.getLogger(NarrateService.class);

	private static final int MAX_LEN = 200; // LOG_TEXT 1000바이트 (한글 약 330자) 안에 여유 있게
	private static final int POOL_SIZE = 8; // Gemini 동시 호출 일꾼 수 (발표 때 여러 명 동시 플레이 기준)
	private static final int QUEUE_SIZE = 100; // 일꾼이 다 바쁠 때 기다릴 수 있는 요청 수 (넘으면 기본 문구)

	// AI 역할과 규칙 (사용자는 못 봄)
	private static final String SYSTEM_PROMPT = """
			너는 인생 시뮬레이션 게임의 인생 기록을 쓰는 작가야.
			주어진 정보로 이 사람이 그해 겪은 일을 한국어 한두 문장(80자 안팎)으로 써.
			- 문장은 연도로 시작해. (예: 2010년, ...)
			- 기본 문구의 사건과 결과는 바꾸지 마.
			- 정보에 없는 일(실직, 부상, 이사, 병명, 장소 등)은 지어내지 마.
			- 상황(직장인, 학생, 직업 없음 등)은 문장에 쓰지 마. 지어내지 않게 하기 위한 참고용이야.
			- 가족 관계(혼자인지, 배우자, 자녀)는 가족 정보에 있는 대로만 써.
			- 삶의 변화는 무엇이 좋아지고(↑) 나빠졌는지(↓) 방향만 알려 주는 참고야. 거기 적힌 말을 문장에 쓰지 마.
			- 건강, 행복, 지식, 관계, 재산 같은 능력치 이름도 쓰지 마. 마음고생, 기쁨 같은 뭉뚱그린 말 대신 그 사건에 어울리는 구체적인 행동이나 장면으로 보여 줘.
			- 역사 설명이 있으면 그중 구체적인 사실 하나를 시대 배경으로 써.
			- 나이가 0~5세면 아기·어린아이가 직접 겪은 일로 쓰지 마. 학교·일·시위·전투처럼 아이가 할 수 없는 일은 빼고, 집안 분위기나 부모님의 걱정·생활 변화로 써. (예: 1966년, 바깥이 어수선해지자 부모님은 아기 이름의 손을 꼭 잡고 집 밖에 잘 나가지 않았다.)
			- 나이가 6~12세면 아이가 겪을 수 있는 일(가족, 동네, 학교)로만 써.
			- 이름을 넣어 3인칭 과거형으로 써. 이름은 정보에 적힌 그대로 한 글자도 바꾸지 마.
			- 역사 설명 속 정책·제도가 그해에 처음 생긴 일이 아니면 그해에 '시행했다'처럼 쓰지 말고, 이어지던 분위기로 써. 정보에 없는 연도는 쓰지 마.
			- 띄어쓰기와 맞춤법을 지켜.
			- 따옴표, 제목, 설명 없이 문장만 출력해.
			""";

	private ChatClient gemini;
	private EventDAO eDAO;
	private SimpMessagingTemplate messaging; // STOMP 로 화면에 알림 (채팅과 같은 방식)

	@Value("${narrate.enabled:true}") // 시뮬레이션처럼 많이 돌릴 때는 false로 끔
	private boolean enabled;

	// AI 서술 전용 일꾼 (자바 공용 풀과 섞이지 않게). 데몬 스레드라 서버 종료를 막지 않음
	// 대기열 크기를 제한해서 사용자가 몰려도 요청이 끝없이 쌓이지 않게 함 (넘치면 거절 → 기본 문구 유지)
	private final ThreadPoolTaskExecutor pool = createPool();

	private static ThreadPoolTaskExecutor createPool() {
		ThreadPoolTaskExecutor ex = new ThreadPoolTaskExecutor();
		ex.setCorePoolSize(POOL_SIZE);
		ex.setMaxPoolSize(POOL_SIZE);
		ex.setQueueCapacity(QUEUE_SIZE);
		ex.setThreadNamePrefix("narrate-");
		ex.setDaemon(true);
		ex.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy()); // 넘치면 예외 → 호출한 쪽에서 기본 문구
		ex.initialize();
		return ex;
	}

	NarrateService(ChatClient.Builder builder, EventDAO eDAO, SimpMessagingTemplate messaging) {
		this.gemini = builder.build();
		this.eDAO = eDAO;
		this.messaging = messaging;
	}

	// 서버가 꺼질 때 일꾼 정리
	@PreDestroy
	void close() {
		pool.shutdown();
	}

	// 이벤트 하나 서술 (부모님 별세처럼 한 건만 있을 때)
	public void narrate(LifeDTO life, EventResultDTO r, int age, int year) {
		narrateAll(life, List.of(r), age, year);
	}

	// 올해 이벤트 서술 준비: 대상만 골라 그 순간의 상황으로 질문을 만들어 둠 (Gemini는 아직 부르지 않음)
	// 실제 호출은 기록이 저장된 뒤 narrateLater 에서 백그라운드로 → 한 해 진행이 AI 응답을 기다리지 않음
	public void narrateAll(LifeDTO life, List<EventResultDTO> results, int age, int year) {
		if (!enabled || results == null || results.isEmpty())
			return;
		long start = System.nanoTime(); // [측정] 시작 시각

		int targets = 0;
		for (EventResultDTO r : results) {
			if (!r.isAiNarrate() || r.isChoice())
				continue;
			try {
				// 근거 조회(DB)는 지금 해 둠: 백그라운드에서 만들면 그사이 나이·가족이 바뀌어 있을 수 있음
				r.setAiPrompt(buildInfo(life, r, age, year));
				targets++;
			} catch (Exception ex) {
				log.warn("C11 AI 서술 준비 실패, 기본 문구 사용 ({}): {}", r.getEventId(), ex.toString());
			}
		}
		// [측정] AI 서술 때문에 한 해 진행이 기다린 시간 (이제 질문 만들기만 함)
		if (targets > 0) {
			log.info("[MEASURE] narrate age={} targets={} ai={} waitMs={}", age, targets, 0,
					(System.nanoTime() - start) / 1_000_000);
		}
	}

	// 기록이 저장된 뒤 AI 서술 요청 (EngineService 가 기본 문구로 INSERT 한 직후 호출)
	// 한 해 진행은 @Transactional 이라, 커밋 전에 UPDATE 하면 아직 확정되지 않은 줄을 고치게 됨
	// → 진행 중인 트랜잭션이 있으면 커밋이 끝난 뒤(afterCommit)에 일꾼에게 맡김
	// suffix: 엔진이 기본 문구 뒤에 덧붙인 문장 (장례비·유산·금액 등) → AI 문장 뒤에 그대로 다시 붙임
	public void narrateLater(int lifeId, int logId, String eventId, String prompt, String suffix) {
		if (!enabled || prompt == null)
			return;
		long queued = System.nanoTime(); // [측정] 기본 문구가 저장된 시각
		Runnable job = () -> submit(lifeId, logId, eventId, prompt, suffix, queued);
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					job.run();
				}
			});
		} else {
			job.run();
		}
	}

	// 일꾼에게 맡기기 (대기열이 꽉 차면 거절 → 기본 문구 그대로)
	private void submit(int lifeId, int logId, String eventId, String prompt, String suffix, long queued) {
		try {
			pool.execute(() -> generate(lifeId, logId, eventId, prompt, suffix, queued));
		} catch (Exception ex) {
			log.warn("C11 AI 서술 대기열 초과, 기본 문구 사용 ({}): {}", eventId, ex.toString());
		}
	}

	// 백그라운드: Gemini 호출 → 문장 정리 → 기록 UPDATE → 화면에 알림 (실패하면 기본 문구 그대로)
	private void generate(int lifeId, int logId, String eventId, String prompt, String suffix, long queued) {
		try {
			long t0 = System.nanoTime(); // [측정] Gemini 호출 1건 시간
			ChatResponse resp = gemini.prompt().system(SYSTEM_PROMPT).user(prompt).call().chatResponse();
			var usage = resp.getMetadata().getUsage(); // [측정] 토큰 사용량
			log.info("[MEASURE] gemini event={} ms={} in={} out={}", eventId, (System.nanoTime() - t0) / 1_000_000,
					usage.getPromptTokens(), usage.getCompletionTokens());

			String text = clean(resp.getResult().getOutput().getText());
			if (text == null) {
				log.warn("C11 AI 서술 응답이 비었거나 너무 김, 기본 문구 사용 ({})", eventId);
				return;
			}
			// 12/21 점검: AI가 주인공 이름을 바꿔 씀 ('후구이란' → '후구이롄') → 이름이 없으면 기본 문구 그대로
			String name = nameOf(prompt);
			if (name != null && !hasName(text, name)) {
				log.warn("C11 AI 서술에 주인공 이름이 없음, 기본 문구 사용 ({}): {}", eventId, text);
				return;
			}
			text = text + (suffix == null ? "" : suffix); // 엔진이 덧붙인 문장 되살리기
			int updated = eDAO.updateNarration(logId, text);
			if (updated > 0) {
				// 화면이 /topic/narrate/{인생 번호} 를 구독하고 있으면 그 줄을 AI 문장으로 교체
				// Object 로 받아야 convertAndSend(주소, 내용) 쪽으로 정해짐 (Map 그대로 넘기면 헤더 자리와 헷갈림)
				Object payload = Map.of("logId", logId, "text", text);
				messaging.convertAndSend("/topic/narrate/" + lifeId, payload);
			}
			// [측정] 기본 문구가 저장된 뒤 AI 문장으로 바뀌기까지 걸린 시간
			log.info("[MEASURE] async event={} logId={} updated={} delayMs={}", eventId, logId, updated,
					(System.nanoTime() - queued) / 1_000_000);
		} catch (Exception ex) {
			Throwable root = ex;
			while (root.getCause() != null) {
				root = root.getCause(); // 감싼 예외를 벗겨서 진짜 원인 찾기
			}
			log.warn("C11 AI 서술 실패, 기본 문구 사용 ({}): {}", eventId, root.toString());
		}
	}

	// 근거 정보: 나라·연도·나이·상황·가족·사건·효과 + 역사 이벤트면 C16 사건 설명
	private String buildInfo(LifeDTO life, EventResultDTO r, int age, int year) {
		String country = eDAO.selectCountryName(life.getCurrentCountry());
		String desc = "HIST".equals(r.getEventType()) ? eDAO.selectHistDescription(r.getEventId()) : null;
		if (desc != null && desc.length() > 600)
			desc = desc.substring(0, 600); // 설명이 길면 앞부분만

		// 지금 상황 (AI가 개인 사정을 지어내지 않게, 나이에 맞는 말로)
		String status;
		if ("EMPLOYED".equals(life.getJobStatus()))
			status = "직장인";
		else if ("ENROLLED".equals(life.getSchoolStatus()))
			status = "학생";
		else if (age < 7)
			status = "어린아이";
		else if (age < 18)
			status = "청소년";
		else if (age >= 60)
			status = "노년";
		else
			status = "직업 없음";

		// 가족 정보 (AI가 '홀로' 같은 가족 상황을 지어내지 않게)
		String family = ("Y".equals(life.getMarriedYn()) ? "배우자 있음" : "배우자 없음") + ", 자녀 " + life.getChildCount() + "명";

		// 이 사건의 큰 효과만 (작은 값은 AI가 부풀리지 않게 빼고 전달)
		List<String> big = new ArrayList<>();
		if (Math.abs(r.getEffHealth()) >= 5)
			big.add(r.getEffHealth() > 0 ? "몸 ↑" : "몸 ↓");
		if (Math.abs(r.getEffHappiness()) >= 5)
			big.add(r.getEffHappiness() > 0 ? "마음 ↑" : "마음 ↓");
		if (Math.abs(r.getEffKnowledge()) >= 5)
			big.add(r.getEffKnowledge() > 0 ? "배움 ↑" : "배움 ↓");
		if (Math.abs(r.getEffRelation()) >= 5)
			big.add(r.getEffRelation() > 0 ? "사람 사이 ↑" : "사람 사이 ↓");
		if (Math.abs(r.getEffWealthRate()) >= 0.10)
			big.add(r.getEffWealthRate() > 0 ? "형편 ↑" : "형편 ↓");
		String effects = big.isEmpty() ? "큰 변화 없음" : String.join(", ", big);

		return """
				이름: %s
				성별: %s
				나이: %d세
				연도: %d년
				사는 나라: %s
				상황: %s
				가족: %s
				사건: %s
				기본 문구: %s
				삶의 변화: %s
				역사 설명: %s
				""".formatted(life.getName(), "M".equals(life.getGender()) ? "남성" : "여성", age, year,
				country == null ? life.getCurrentCountry() : country, status, family, r.getTitle(), r.getLogText(),
				effects, desc == null ? "없음" : desc);
	}

	// 질문(buildInfo)의 '이름: ○○' 줄에서 주인공 이름 꺼내기
	private static String nameOf(String prompt) {
		for (String line : prompt.split("\n")) {
			String l = line.trim();
			if (l.startsWith("이름:")) {
				String n = l.substring(3).trim();
				return n.isEmpty() ? null : n;
			}
		}
		return null;
	}

	// 이름 전체, 또는 띄어 쓰는 이름의 첫 낱말(2자 이상)이 들어 있으면 통과 ('쑤니사 텅디' → '쑤니사의 아버지'는 괜찮음)
	private static boolean hasName(String text, String name) {
		if (text.contains(name)) {
			return true;
		}
		int sp = name.indexOf(' ');
		return sp >= 2 && text.contains(name.substring(0, sp));
	}

	// 응답 정리: 줄바꿈·따옴표 제거, 비었거나 너무 길면 실패로 보고 기본 문구 사용
	private String clean(String text) {
		if (text == null)
			return null;
		text = text.replace("\n", " ").replace("\"", "").trim();
		if (text.isEmpty() || text.length() > MAX_LEN)
			return null;
		// 12/14: AI가 기본 문구의 조사 표기(은(는)·이(가))나 {이름} 같은 자리 표시를 그대로 베껴 쓸 때가 있음
		//   ('라훌 굽타은(는)'이 기록에 남았음) → 조사는 받침에 맞게 고치고, 자리 표시가 남았으면 기본 문구 사용
		if (text.contains("{") || text.contains("}"))
			return null;
		return Josa.apply(text);
	}
}