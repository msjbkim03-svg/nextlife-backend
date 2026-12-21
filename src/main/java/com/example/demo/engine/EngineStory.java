package com.example.demo.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

// C03 인생 기록 보강: 해마다 그 사람의 처지(나이·학교·일·가족·형편·능력치·집중·나라·시대)에 맞는 일상 몇 줄
// 큰 사건이 없는 해에도 "그해에 무엇을 하며 지냈는지"가 기록에 남게 함
// - 한 해 기록이 너무 비거나 넘치지 않게: 이벤트(C09·C10, 장윤아님)·진학 기록과 합쳐 한 해 4~5줄쯤 되게 일상 줄 수를 정함
// - 문장 대부분은 능력치·돈에 영향 없음. 경조사(결혼식 축의금·부조금·돌잔치 등)만 돈이 나감 (cost)
//   cost = 그 나라 중위 소득 대비 비율, 실제 금액·차감은 EngineService.storyLines 가 계산
//   (12/11 한국 체감 기준으로 다시 맞춤: 중위 소득 약 2,900만 원일 때 친구 결혼식 축의금 11만 원쯤 = 0.4%,
//    벌이에 따라 spendScale 로 늘고 줄며, 벌이가 없거나 빚이 있으면 음식 준비만 거듦)
// - 결혼·출산·사망·이민·실직 같은 사건 문장은 이벤트와 겹치지 않게 넣지 않음
// - 시대 문장(TV·전화·컴퓨터·인터넷·스마트폰)은 그 물건이 흔해진 해부터, 세계 소식은 그해에 한 번
final class EngineStory {

	private EngineStory() {
	}

	// 고른 문장 한 줄 (cost > 0 이면 경조사 등으로 돈이 나감)
	static final class Story {
		final String text;
		final double cost;
		final String id; // 문장 틀 번호 (살림 내역 이름 고르기: cer_wedding → 축의금 …)

		Story(String text, double cost) {
			this(text, cost, null);
		}

		Story(String text, double cost, String id) {
			this.text = text;
			this.cost = cost;
			this.id = id;
		}
	}

	// 자녀 정보 (가족 칸과 같은 계산, EngineService.storyKids): 살아 있는 자녀 나이들 + 가장 큰 손주 나이 (손주 없으면 -1)
	//   12/21 플레이 점검: 44세에 첫아이를 낳은 해에 '아이 학교 발표회', 아이가 14살인데 '손주들이 들이닥쳐'가 나왔음
	static final class Kids {
		final List<Integer> ages;
		final int grandMax;

		Kids(List<Integer> ages, int grandMax) {
			this.ages = ages;
			this.grandMax = grandMax;
		}
	}

	// 아이 나이가 맞아야 나오는 줄: 줄 번호 → {자녀 최소 나이, 최대 나이} (그 나이대 자녀가 한 명이라도 있어야 함)
	private static final Map<String, int[]> KID_AGE = Map.of(
			"cer_kidschool", new int[] { 7, 18 },   // 학원비·교복·수업료
			"fam_kid_school", new int[] { 6, 15 },  // 학교 발표회
			"fam_kid_sick", new int[] { 0, 12 },    // 이마가 불덩이
			"fam_kid_laugh", new int[] { 3, 12 },   // 혼자 해냈다며 달려와 자랑
			"old_visit", new int[] { 25, 200 });    // 자녀들이 번갈아 찾아와

	private static boolean kidOk(String id, Kids k) {
		if (k == null) {
			return true; // 자녀 정보를 모르면 예전처럼 (자녀 수만 봄)
		}
		int[] r = KID_AGE.get(id);
		if (r != null) {
			for (int a : k.ages) {
				if (a >= r[0] && a <= r[1]) {
					return true;
				}
			}
			return false;
		}
		if (id.equals("old_grand") || id.equals("old_grand2")) {
			return k.grandMax >= 2; // 손주가 걸어 다닐 만큼은 커야 '들이닥쳐'·'손을 잡고'
		}
		if (id.equals("old_story")) {
			return k.grandMax >= 22; // 증손주: 맏손주가 어른이 돼야
		}
		return true;
	}

	// 한 줄짜리 일상 문장 틀
	private static final class Line {
		final String id;
		final int minAge;
		final int maxAge;
		final int weight;
		final Predicate<LifeDTO> when;
		final String text;
		final double cost;  // 중위 소득 대비 지출 (0이면 돈 영향 없음)
		final int fromYear; // 이 해부터 (0이면 제한 없음)

		Line(String id, int minAge, int maxAge, int weight, Predicate<LifeDTO> when, String text) {
			this(id, minAge, maxAge, weight, when, text, 0, 0);
		}

		Line(String id, int minAge, int maxAge, int weight, Predicate<LifeDTO> when, String text, double cost, int fromYear) {
			this.id = id;
			this.minAge = minAge;
			this.maxAge = maxAge;
			this.weight = weight;
			this.when = when;
			this.text = text;
			this.cost = cost;
			this.fromYear = fromYear;
		}
	}

	// 조건 줄임말
	private static boolean enrolled(LifeDTO l) { return "ENROLLED".equals(l.getSchoolStatus()); }
	private static boolean working(LifeDTO l) { return "EMPLOYED".equals(l.getJobStatus()); }
	// 회사에 다니는 사람 (가게 사장 JOB_OWNER 는 빼고: 윗사람·직장 동료가 없음)
	private static boolean employee(LifeDTO l) { return working(l) && !"JOB_OWNER".equals(l.getJobId()); }
	private static boolean jobless(LifeDTO l) { return "UNEMPLOYED".equals(l.getJobStatus()); }
	private static boolean married(LifeDTO l) { return "Y".equals(l.getMarriedYn()); }
	private static boolean parents(LifeDTO l) { return !"N".equals(l.getParentAlive()); }
	private static boolean rural(LifeDTO l) { return !"Y".equals(l.getIsUrban()); }
	private static boolean poor(LifeDTO l) { return l.getWealthClass() <= 2; }
	private static boolean rich(LifeDTO l) { return l.getWealthClass() >= 4; }
	private static boolean focus(LifeDTO l, String f) { return f.equals(l.getFocusCode()); }
	private static boolean hasMoney(LifeDTO l) { return l.getAssets() > 0 || l.getIncome() > 0; }
	private static boolean owns(LifeDTO l, String id) { return l.getOwns() != null && l.getOwns().contains(id); }
	// 지금 연도 (나이 기준 대략)
	private static int yr(LifeDTO l) { return l.getBirthYear() + l.getCurrentAge(); }
	// 아직 가난한 나라·시대 (1인당 GDP 5천 달러 아래, GDP를 모르면 1980년 전)
	private static boolean lowGdp(LifeDTO l) { return l.getGdpPerCapita() != null ? l.getGdpPerCapita() < 5000 : yr(l) < 1980; }
	// 1인당 GDP (달러, 모르면 시대로 어림)
	private static double gdp(LifeDTO l) { return l.getGdpPerCapita() != null ? l.getGdpPerCapita() : yr(l) < 1980 ? 1000 : 8000; }
	private static final Set<String> CRAM_CC = Set.of("KOR", "CHN", "JPN", "TWN", "HKG", "SGP", "VNM");
	// 병역 중 (SVC-ON 토큰)
	private static boolean serving(LifeDTO l) { return owns(l, "SVC-ON"); }
	// 농사짓는 집: 농사·어업 일을 하거나, 시골에서 일하지 않는 사람(아이·노인)이 가난한 나라·시대에 사는 경우
	private static boolean farmer(LifeDTO l) {
		if (!rural(l)) return false;
		if (working(l)) {
			String n = l.getJobName();
			return n != null && (n.contains("농") || n.contains("어부") || n.contains("어업") || n.contains("목축") || n.contains("과수"));
		}
		return lowGdp(l) && !rich(l);
	}

	// 이 인생에 이 줄(시대 물건 등)이 이미 나왔는지 (엔진 선택지: 휴대폰이 생긴 사람만 '잠들기 전 휴대폰')
	public static void mark(int lifeId, String id) {
		ONCE.computeIfAbsent(lifeId, k -> ConcurrentHashMap.newKeySet()).add(id);
	}

	public static boolean had(int lifeId, String id) {
		Set<String> s = ONCE.get(lifeId);
		return s != null && s.contains(id);
	}
	private static boolean level(LifeDTO l, String lv) { return enrolled(l) && lv.equals(l.getEduLevel()); }
	// 학교 밖 아이: 막 졸업한 해(초등 졸업 무렵)는 빼기 - "졸업했다"와 "또래를 부러워했다"가 같은 해에 나오지 않게
	private static boolean outOfSchool(LifeDTO l) { return !enrolled(l) && !("GRADUATED".equals(l.getSchoolStatus()) && l.getCurrentAge() <= 14); }

	private static final Predicate<LifeDTO> ANY = l -> true;

	// {명절}: 나라 명절, {나이}: 나이
	private static final List<Line> LINES = List.of(
			// ── 아기 (0~2세) ──
			new Line("baby_vacc", 0, 0, 3, l -> l.getWealthClass() >= 2 || !rural(l), "보건소에서 첫 예방주사를 맞고 한참을 울었다. 집에 오는 길에는 품에 안겨 곤히 잠들었다."),
			new Line("baby_novacc", 0, 1, 2, l -> poor(l) && rural(l), "주사를 놓아 줄 보건소는 걸어서 하루 거리였다. 예방접종은 다음, 또 다음으로 밀렸다."),
			new Line("baby_cry", 0, 1, 2, ANY, "밤마다 울음을 터뜨렸다. 식구들은 번갈아 등을 토닥이다 새벽을 맞곤 했다."),
			new Line("baby_smile", 0, 0, 3, ANY, "누군가와 눈이 마주치자 처음으로 방긋 웃었다. 그 웃음 한 번에 온 집 안이 환해졌다."),
			new Line("baby_tooth", 0, 1, 2, ANY, "잇몸 사이로 하얀 이가 빼꼼 올라왔다. 손에 잡히는 건 죄다 입으로 가져가 깨물었다."),
			new Line("baby_word", 1, 1, 3, ANY, "옹알이 끝에 첫 단어가 또렷이 튀어나왔다. 엄마를 부르는 소리였다."),
			new Line("baby_walk", 1, 1, 3, ANY, "식탁 다리를 붙잡고 일어서더니 아장아장 첫걸음을 내디뎠다. 지켜보던 식구들이 손뼉을 쳤다."),
			new Line("baby_bday1", 1, 1, 3, ANY, "첫 생일 돌상 앞에 앉아 실타래와 연필 사이에서 한참을 망설였다. 둘러선 친척들이 웃음을 터뜨렸다."),
			new Line("baby_hold", 0, 2, 2, l -> rural(l) && !rich(l) && lowGdp(l), "밭일하는 어른들 곁에서 할머니 등에 매달려 꾸벅꾸벅 졸았다."),
			new Line("baby_story", 1, 3, 2, l -> parents(l), "불을 끄고 누우면 부모님이 옛날이야기를 하나씩 풀어 주셨다. 끝까지 들은 날은 거의 없었다."),
			new Line("baby_play", 2, 2, 2, ANY, "흙을 한 줌 쥐고 나뭇가지로 땅바닥에 금을 그으며 반나절을 보냈다."),
			new Line("baby_mud", 2, 4, 2, ANY, "모래밭에서 실컷 뒹굴고 돌아왔다. 신발을 털자 모래가 한 줌씩 쏟아졌다."),
			new Line("baby_climb", 2, 4, 2, ANY, "의자를 딛고 찬장 꼭대기까지 기어올랐다. 그날부터 어른들은 의자를 식탁 밑에 밀어 넣었다."),
			new Line("baby_why", 2, 4, 2, ANY, "하늘은 왜 파래, 개는 왜 짖어. 끝없는 질문에 어른들이 두 손을 들었다."),
			new Line("baby_sick", 1, 3, 2, l -> l.getHealth() < 70 && parents(l), "열꽃이 오른 채 며칠을 앓았다. 이마에 얹힌 젖은 수건은 밤새 식을 틈이 없었다."),
			new Line("baby_diarrhea", 0, 4, 2, l -> poor(l) && lowGdp(l) && l.getHealth() < 75, "설사가 며칠째 멎지 않았다. 끓여 식힌 물에 소금을 타 조금씩 받아 마시며 겨우 기운을 찾았다."),

			// ── 어린 시절 (3~5세) ──
			new Line("kid_holiday", 3, 12, 3, ANY, "{명절}에 새 옷을 차려입고 어른들께 인사를 다녔다. 저녁엔 온 식구가 모여 상다리가 휘도록 차린 음식을 나눠 먹었다."),
			new Line("kid_outside", 3, 9, 3, ANY, "해 질 녘까지 골목에서 숨바꼭질을 했다. 밥 먹으라는 소리가 세 번은 들려야 집에 갔다."),
			new Line("kid_book", 3, 6, 2, l -> l.getWealthClass() >= 3, "모서리가 닳아 둥글어진 그림책을 들고 다니며 아무나 붙잡고 읽어 달라고 졸랐다."),
			new Line("kid_stones", 3, 7, 2, l -> poor(l), "장난감 대신 납작한 돌과 병뚜껑을 모았다. 그걸로 하는 놀이 규칙은 날마다 새로 생겼다."),
			new Line("kid_snack", 3, 7, 2, ANY, "장 보러 가는 어른 손을 붙잡고 시장을 따라나섰다. 졸라서 얻은 과자 봉지를 품에 꼭 안고 돌아왔다."),
			new Line("kid_fall", 3, 9, 2, ANY, "달리다 돌부리에 걸려 무릎이 깨졌다. 딱지가 앉기도 전에 다시 뛰어나갔다."),
			new Line("kid_bday5", 5, 5, 3, ANY, "다섯 살 생일, 손가락 다섯 개를 쫙 펴 보이며 만나는 사람마다 나이를 알려 주었다."),
			new Line("kid_dream", 5, 8, 2, ANY, "어제는 소방관, 오늘은 과자 가게 주인. 장래 희망이 하루가 멀다 하고 바뀌었다."),
			// 유치원: 잘사는 나라거나, 집이 넉넉하면 조금 가난한 나라에서도
			new Line("kid_kinder", 3, 5, 3, l -> gdp(l) > 4000 || l.getWealthClass() >= 4 && gdp(l) > 1300 || l.getWealthClass() >= 5 && gdp(l) > 800, "작은 가방을 메고 유치원에 다니기 시작했다. 줄 서기와 차례 기다리기를 거기서 처음으로 배웠다."),
			// ── 집안 형편 ──
			new Line("fam_maid", 1, 6, 2, l -> l.getWealthClass() >= 5 && gdp(l) < 25000, "집안일을 맡아 주는 아주머니가 한집에 살았다. 낮잠에서 깨면 늘 그 손부터 찾았다."),
			new Line("fam_room", 6, 11, 2, l -> rich(l) && (gdp(l) > 3000 || l.getWealthClass() >= 5), "작은 책상 하나 겨우 들어가는 내 방이 생겼다. 방문에 이름을 써 붙였다."),
			new Line("fam_trip", 5, 14, 2, l -> rich(l) && (gdp(l) > 4000 || l.getWealthClass() >= 5), "방학 첫 주, 온 식구가 짐을 꾸려 바닷가로 떠났다. 돌아오는 길에는 모두 깊이 잠들었다."),
			new Line("fam_room1", 2, 12, 2, l -> poor(l) && !rural(l) && gdp(l) < 12000, "단칸방에 식구가 다 누우면 돌아눕기도 어려웠다. 밥상을 접어야 이불을 펼 수 있었다."),
			new Line("fam_clothes", 4, 12, 2, l -> poor(l) && gdp(l) < 6000, "누군가 입다 물려준 옷의 소매를 접어 입었다. 새 옷 냄새는 명절 무렵에나 맡아 볼 수 있었다."),
			new Line("fam_hungry", 0, 17, 2, l -> poor(l) && gdp(l) < 1800, "흉년이 든 해였다. 저녁 죽은 날마다 묽어졌고, 식구들은 일찍 잠자리에 들어 허기를 잊었다."),
			new Line("kid_academy", 9, 13, 3, l -> enrolled(l) && CRAM_CC.contains(l.getCurrentCountry()) && l.getWealthClass() >= 2 && gdp(l) > 2500,
					"종례가 끝나면 학원 가방으로 바꿔 메고 다음 건물로 달려갔다. 마지막 수업이 끝나면 하늘에 별이 떠 있었다."),
			new Line("kid_grandpa", 3, 8, 2, ANY, "할아버지가 주머니에서 사탕을 꺼내 아무도 모르게 손에 쥐여 주셨다. 둘만의 비밀이 하나 생겼다."),
			new Line("kid_draw", 3, 7, 2, ANY, "크레파스를 쥐면 해 가는 줄 몰랐다. 도화지가 모자라 벽지에까지 해님을 그려 넣었다가 꾸중을 들었다."),
			new Line("kid_animal", 3, 8, 2, l -> rural(l), "마당에 풀어 놓은 닭을 잡겠다고 쫓아다니다 넘어지기 일쑤였다. 신이 난 건 누렁이뿐이었다."),
			new Line("kid_dark", 3, 6, 2, ANY, "밤에 화장실이 급해도 깜깜한 복도가 무서웠다. 결국 옆에서 자는 형제를 흔들어 깨웠다."),
			new Line("kid_sibfight", 3, 12, 2, ANY, "장난감 하나를 두고 형제끼리 울고불고 싸웠다. 저녁상 앞에서는 언제 그랬냐는 듯 나란히 앉았다."),
			new Line("kid_help", 4, 9, 2, l -> (poor(l) || rural(l)) && lowGdp(l), "제 몸만 한 물동이를 들고 어른들을 따라 우물까지 오갔다. 집에 닿을 무렵엔 절반이 쏟아지고 없었다."),
			new Line("kid_rain", 3, 9, 2, ANY, "장대비가 쏟아지자 물웅덩이만 골라 밟고 다녔다. 양말까지 흠뻑 젖어 들어왔다."),

			// ── 학교 다니는 아이 (6~14세) ──
			new Line("sch_pass", 6, 18, 3, l -> enrolled(l) && l.getKnowledge() >= 35 && l.getKnowledge() < 65, "성적표에는 중간쯤의 숫자들이 나란히 적혀 있었다. 혼나지도 칭찬받지도 않고 새 학년 교실로 옮겼다."),
			new Line("sch_good", 6, 18, 3, l -> enrolled(l) && l.getKnowledge() >= 65, "성적표를 나눠 주던 선생님이 이름을 부르며 잘했다고 했다. 집에 가는 발걸음이 가벼웠다."),
			new Line("sch_hard", 6, 18, 3, l -> enrolled(l) && l.getKnowledge() < 35, "칠판 글씨를 받아 적기에도 숨이 찼다. 풀지 못한 숙제 공책을 펴 놓고 늦게까지 앉아 있었다."),
			new Line("sch_friend", 6, 16, 2, l -> l.getRelation() >= 55, "어딜 가든 붙어 다니는 단짝이 생겼다. 간식도 비밀도 반씩 나눴다."),
			new Line("sch_fight", 6, 16, 2, ANY, "사소한 말 한마디로 친구와 등을 돌렸다. 사흘 뒤 쪽지 한 장으로 다시 말을 텄다."),
			new Line("sch_lonely", 6, 16, 2, l -> l.getRelation() < 40, "또래들 무리에 끼지 못해 혼자 걷는 길이 길게 느껴졌다."),
			new Line("sch_teacher", 7, 17, 2, l -> enrolled(l), "수업 때마다 눈을 맞춰 주는 선생님을 만났다. 그 과목 책만큼은 먼저 펼쳐 보게 됐다."),
			new Line("sch_chores", 6, 14, 2, l -> enrolled(l) && (focus(l, "HOUSE") || poor(l)), "수업이 끝나면 가방을 던져 놓고 빨래를 걷고 저녁 쌀을 씻었다."),
			new Line("sch_sport", 6, 18, 3, l -> focus(l, "SPORT"), "흙먼지 날리는 공터에서 날이 저물도록 공을 찼다. 편을 가를 때면 늘 먼저 뽑혔다."),
			new Line("sch_hobby", 6, 18, 3, l -> focus(l, "HOBBY"), "좋아하는 일에 한번 손을 대면 밥 먹으라는 소리도 귀에 들어오지 않았다."),
			new Line("sch_study", 6, 18, 3, l -> focus(l, "STUDY") && enrolled(l), "책상 위 스탠드가 꺼지는 시각이 점점 늦어졌다."),
			new Line("sch_play", 6, 16, 3, l -> focus(l, "PLAY"), "틈만 나면 친구들과 패를 지어 동네 구석구석을 쏘다녔다."),
			new Line("sch_walk", 6, 14, 2, l -> rural(l) && enrolled(l) && (lowGdp(l) || poor(l)), "등굣길은 논둑을 지나 고개 하나를 넘는 먼 길이었다. 비가 오면 신발을 벗어 들고 걸었다."),
			new Line("sch_sportsday", 7, 12, 3, l -> enrolled(l), "운동회 날, 바통을 넘겨받고 이를 악물고 달렸다. 결승선 너머에서 반 아이들이 소리를 질렀다."),
			new Line("sch_trip", 9, 17, 2, l -> enrolled(l) && !poor(l), "수학여행 버스에서 목청껏 노래를 불렀다. 낯선 도시 숙소에서는 베개 싸움을 하다 선생님께 들켰다."),
			new Line("sch_notrip", 9, 17, 2, l -> enrolled(l) && poor(l), "수학여행비를 낼 수 없었다. 텅 빈 교실에서 자습을 하며 사흘을 보냈다."),
			new Line("sch_homework", 7, 13, 2, l -> enrolled(l), "개학 전날 밤, 한 달 치 일기를 날씨까지 지어내며 몰아 썼다."),
			new Line("sch_class_role", 8, 14, 2, l -> enrolled(l) && l.getRelation() >= 50, "반장 선거에 나가 교탁 앞에 섰다. 밤새 외운 말은 절반도 생각나지 않았다."),
			new Line("sch_lunch", 6, 12, 2, l -> enrolled(l) && poor(l), "도시락 뚜껑을 열면 늘 같은 반찬이었다. 친구들 앞에서는 뚜껑을 반쯤만 열고 먹었다."),
			new Line("sch_library", 8, 16, 2, l -> enrolled(l) && l.getKnowledge() >= 55, "도서관 대출 카드에 내 이름이 줄줄이 늘어 갔다. 이불 속에서 손전등을 켜고 책장을 넘겼다."),
			new Line("sch_bully", 8, 15, 1, l -> enrolled(l) && l.getRelation() < 45, "교문 앞에서 기다리는 아이들이 있었다. 일부러 먼 길을 돌아 학교에 갔다."),
			new Line("sch_cram", 10, 18, 2, l -> enrolled(l) && rich(l) && !rural(l), "학교 정문을 나서면 곧장 학원으로 향했다. 현관 불을 켜는 건 늘 밤 열 시가 넘어서였다."),
			new Line("sch_award", 8, 17, 1, l -> enrolled(l) && l.getKnowledge() >= 75, "글짓기 대회에서 상을 탔다. 상장이 구겨질세라 두 손으로 받쳐 들고 집까지 걸어갔다."),
			new Line("sch_vacation", 7, 15, 2, l -> rural(l) && enrolled(l), "방학 내내 냇가에서 살다시피 했다. 맨손으로 물고기를 잡겠다고 물속을 헤집었다."),
			new Line("sch_cousins", 7, 15, 2, l -> enrolled(l), "방학이라 사촌들이 놀러 왔다. 며칠 동안 한 이불을 덮고 자며 밤마다 수다를 떨었다."),
			new Line("noschool_work", 6, 14, 3, l -> outOfSchool(l) && farmer(l), "또래들이 교실에 앉아 있을 시간에 밭고랑에 쪼그려 앉아 김을 맸다."),
			new Line("noschool_care", 6, 14, 3, l -> outOfSchool(l), "어린 동생을 등에 업고 돌보며 하루를 보냈다."),
			new Line("noschool_envy", 7, 14, 2, l -> outOfSchool(l), "책가방을 멘 아이들이 줄지어 지나가는 길가에서 한참을 서 있었다."),
			new Line("noschool_street", 9, 15, 2, l -> !enrolled(l) && !rural(l) && poor(l), "시장 짐꾼들 틈에 끼어 보따리를 날랐다. 손에 쥔 동전 몇 개가 하루 품삯이었다."),

			// ── 십대 (12~19세) ──
			new Line("teen_grow", 12, 15, 2, ANY, "한 해 사이 키가 훌쩍 커서 지난겨울 바지가 발목 위로 올라왔다."),
			new Line("teen_voice", 12, 15, 2, l -> "M".equals(l.getGender()), "말할 때마다 목소리가 갈라져 나왔다. 친구들이 흉내를 내며 놀렸다."),
			new Line("teen_crush", 13, 19, 2, ANY, "자꾸 눈길이 가는 친구가 생겼다. 그 이름을 공책 귀퉁이에 썼다가 까맣게 덧칠했다."),
			new Line("teen_letter", 14, 19, 1, ANY, "밤새 고쳐 쓴 편지를 가방에 넣고 다녔다. 끝내 건네지 못한 채 계절이 바뀌었다."),
			new Line("teen_parent", 13, 19, 2, l -> parents(l), "앞으로 무엇을 할지를 두고 부모님과 언성을 높였다. 그날 저녁은 각자 다른 방에서 먹었다."),
			new Line("teen_door", 13, 17, 2, l -> parents(l), "방문을 닫는 소리가 잦아졌다. 문밖에서 부모님이 서운한 기색으로 서성였다."),
			new Line("teen_exam", 15, 19, 3, l -> level(l, "HIGH"), "시험 기간, 책상 위에 문제집이 탑처럼 쌓였다. 새벽에 깨어 보면 연필을 쥔 채였다."),
			new Line("teen_entrance", 17, 19, 3, l -> level(l, "HIGH") && l.getKnowledge() >= 45, "입시를 앞둔 한 해, 달력의 날짜를 하나씩 지워 가며 책상 앞을 지켰다."),
			new Line("teen_future", 15, 19, 2, l -> enrolled(l), "어떤 어른이 되고 싶은지 처음으로 진지하게 따져 보았다. 답은 쉽게 나오지 않았다."),
			new Line("teen_job", 14, 19, 2, l -> poor(l) && enrolled(l), "방학 동안 일을 해서 처음으로 내 손으로 돈을 벌었다. 봉투를 몇 번이나 열어 보았다."),
			new Line("teen_music", 13, 19, 2, ANY, "마음에 드는 노래 하나를 하루에도 수십 번씩 돌려 들었다."),
			new Line("teen_band", 14, 19, 1, l -> focus(l, "HOBBY"), "친구들과 밴드를 꾸려 창고에서 연습했다. 이웃집에서 시끄럽다며 문을 두드렸다."),
			new Line("teen_star", 13, 18, 2, ANY, "좋아하는 가수의 사진을 책상 유리 밑에 끼워 두고 날마다 들여다보았다."),
			new Line("teen_secret", 13, 18, 2, l -> l.getRelation() >= 50, "친구네 집에서 자며 불을 끈 뒤에도 소곤소곤 비밀 이야기를 이어 갔다."),
			new Line("teen_mirror", 13, 17, 2, ANY, "집을 나서기 전 거울 앞에서 앞머리를 몇 번이고 다시 만졌다."),
			new Line("teen_sports", 13, 19, 2, l -> focus(l, "SPORT") && enrolled(l), "학교 대표로 대회에 나갔다. 마지막 휘슬이 울릴 때까지 경기장을 누볐다."),
			new Line("teen_chores", 12, 18, 2, l -> rural(l) && outOfSchool(l) && lowGdp(l), "어른 한 사람 몫의 일을 떠맡았다. 손바닥에 굳은살이 박였다."),

			// ── 시대 물건 (그 물건이 흔해진 해부터) ──
			new Line("era_radio", 5, 60, 2, l -> l.getWealthClass() >= 3 && yr(l) < 1975, "집에 라디오가 들어왔다. 저녁이면 식구들이 그 앞에 모여 앉아 귀를 기울였다.", 0, 1950),
			new Line("era_tv", 5, 70, 2, l -> l.getWealthClass() >= 3 && !rural(l) && yr(l) < 1992, "집에 텔레비전이 들어왔다. 만화가 하는 시간이면 동네 아이들이 마루까지 들어찼다.", 0, 1970),
			new Line("era_phone", 15, 80, 2, l -> !rural(l) && l.getWealthClass() >= 3 && yr(l) < 1998, "거실 한쪽에 전화기가 놓였다. 첫 통화는 괜히 목소리를 가다듬고 받았다.", 0, 1980),
			new Line("era_pc", 10, 60, 2, l -> l.getWealthClass() >= 3 && !rural(l) && yr(l) < 2012, "책상 위에 내 컴퓨터가 생겼다. 모니터 불빛 아래서 새벽까지 자판을 두드렸다.", 0, 1995),
			new Line("era_net", 10, 70, 2, ANY, "처음으로 인터넷에 접속해 밤새 이곳저곳을 눌러 보았다. 모르는 세상이 끝없이 이어졌다.", 0, 2002),
			// 휴대전화는 스마트폰이 흔해지기 전(2013년 전)까지만, 돈 쓰기로 이미 산 사람은 빼고
			new Line("era_mobile", 13, 75, 2, l -> l.getBirthYear() + l.getCurrentAge() < 2013 && !owns(l, "CELL") && !owns(l, "PHONE"), "주머니에 쏙 들어가는 휴대전화가 생겼다. 울리지도 않는데 자꾸 꺼내 화면을 확인했다.", 0, 2005),
			// 첫 스마트폰은 이야기 한 줄이 아니라 EngineService.phoneYear 에서 흔해진 해에 바로 장만
			new Line("era_video", 20, 90, 2, ANY, "멀리 사는 가족과 영상 통화를 했다. 작은 화면 속 얼굴을 보며 한참을 웃었다.", 0, 2016),

			// ── 대학생 ──
			new Line("uni_life", 18, 30, 3, l -> level(l, "UNI") || level(l, "GRAD"), "강의실과 도서관 사이를 바쁘게 오갔다. 과제 마감에 쫓기면서도 새 친구들과 학교 앞 밥집을 드나들었다."),
			new Line("uni_club", 18, 26, 2, l -> level(l, "UNI"), "동아리 방을 제집처럼 드나들었다. 선후배들과 어울리다 막차를 놓친 날이 많았다."),
			new Line("uni_part", 18, 30, 3, l -> focus(l, "PARTTIME"), "아르바이트를 마치고 막차에 몸을 실었다. 창에 비친 얼굴이 피곤해 보였다."),
			new Line("uni_prep", 18, 30, 3, l -> focus(l, "JOB_PREP"), "자기소개서 첫 문장을 지웠다 다시 쓰기를 수십 번 했다. 원서 마감일이 달력에 빨갛게 표시돼 있었다."),

			// ── 일하는 어른 ──
			new Line("work_used", 16, 70, 3, l -> working(l) && l.getJobYears() <= 3, "처음엔 서툴던 일이 손에 붙었다. 같은 일을 절반의 시간에 끝내게 됐다."),
			new Line("work_tired", 16, 70, 2, l -> working(l) && l.getHealth() < 55, "몸이 버티지 못하고 끝내 몸살을 앓았다. 며칠을 누워 천장만 바라봤다."),
			new Line("work_praise", 16, 70, 3, l -> employee(l) && focus(l, "WORK"), "맡은 일을 깔끔하게 끝내자 윗사람이 어깨를 두드리며 수고했다고 했다."),
			new Line("work_balance", 16, 70, 2, l -> working(l) && focus(l, "BALANCE"), "퇴근 시간이 되면 미련 없이 자리에서 일어났다. 저녁은 온전히 내 몫으로 남겨 두었다."),
			new Line("work_parents", 18, 55, 2, l -> working(l) && parents(l), "월급날, 봉투 하나를 따로 챙겨 부모님께 드렸다. 괜찮다고 손사래를 치시다가도 끝내 받아 넣으셨다.", 0.01, 0),
			new Line("work_commute", 18, 64, 2, l -> working(l) && !rural(l), "출근길 버스는 발 디딜 틈이 없었다. 손잡이에 매달려 꾸벅꾸벅 졸았다."),
			new Line("work_farm", 16, 70, 2, l -> working(l) && farmer(l), "새벽마다 하늘부터 올려다보았다. 비 소식에 따라 씨 뿌릴 날과 거둘 날이 정해졌다."),
			new Line("work_harvest", 16, 75, 2, l -> farmer(l), "곡식이 알차게 여물었다. 가득 찬 곳간 문을 닫으며 한숨 놓았다."),
			new Line("work_drought", 16, 75, 2, l -> farmer(l), "가뭄이 길었다. 갈라진 논바닥을 내려다보며 올해 거둘 것을 셈하다 그만두었다."),
			new Line("work_learn", 18, 64, 3, l -> focus(l, "SELF_DEV") && working(l), "퇴근길에 학원에 들러 새로운 걸 배웠다. 졸린 눈을 비비며 필기를 했다."),
			new Line("self_learn", 15, 64, 3, l -> focus(l, "SELF_DEV") && !working(l) && !enrolled(l), "도서관 구석에 자리를 정해 두고 날마다 나갔다. 혼자 세운 공부 계획표가 벽에 붙어 있었다."),
			new Line("work_overtime", 22, 60, 2, l -> working(l) && focus(l, "WORK"), "일터 불이 꺼질 때까지 자리를 지키는 날이 이어졌다. 집에는 씻고 잠만 자러 들어갔다."),
			new Line("work_dinner", 22, 60, 2, l -> employee(l) && !rural(l), "회식 자리가 길어졌다. 고기 굽는 연기 사이로 동료들의 속 깊은 이야기를 들었다."),
			new Line("jobless_search", 16, 64, 3, l -> jobless(l) && !serving(l), "이력서를 들고 이곳저곳 문을 두드렸다. 돌아오는 대답은 대개 나중에 연락하겠다는 말이었다."),
			new Line("jobless_day", 16, 64, 2, l -> jobless(l) && poor(l) && !serving(l), "새벽 인력사무소 앞에서 그날 일거리를 기다렸다. 허탕 치고 돌아오는 날도 있었다."),

			// ── 경조사 (돈이 나감) ──
			new Line("cer_wedding", 22, 45, 3, l -> hasMoney(l), "친구 결혼식에서 축의금 봉투를 건네고 신랑 신부와 사진을 찍었다. | 오래 연락이 뜸했던 친구의 청첩장을 들고 식장을 찾았다. 축의금을 내고 앞줄에서 힘껏 박수를 쳤다. | 마이크를 쥔 손이 떨렸다. 친구 결혼식 사회를 보며 두 사람의 이름을 또박또박 불렀다.", 0.004, 0),
			new Line("cer_wedding2", 25, 65, 2, l -> hasMoney(l) && employee(l), "동료의 결혼식장 로비에서 회사 사람들과 마주쳐 어색하게 인사를 나눴다. | 아끼던 직장 후배가 결혼했다. 식이 끝나고 따로 불러 앞날을 빌어 주었다. | 회사 사람들과 우르르 동료 결혼식에 가서 단체 사진 맨 뒷줄에 섰다.", 0.0025, 0),
			// 12/21: 다이아수저 집 18세에게도 나왔음 (첫 월급 전이라 벌이·재산 0) → 넉넉한 집은 빼기
			new Line("cer_wedding0", 18, 45, 2, l -> !hasMoney(l) && !rich(l), "축의금 낼 돈이 없어 친구 혼례 잔치 부엌에서 하루 종일 음식을 날랐다."),
			new Line("cer_funeral", 30, 90, 2, l -> hasMoney(l), "친척 어른의 빈소에 들러 향을 올리고 부조금 봉투를 놓고 왔다. | 멀리 사는 친척 어른의 부고를 받고 밤기차를 탔다. 상주의 손을 꼭 잡아 드렸다. | 지인의 부모님 빈소를 찾았다. 검은 옷을 벗고도 한참 마음이 무거웠다. | 오래 알고 지낸 이웃의 장례식에 갔다. 사진 속 얼굴은 늘 마주치던 그 얼굴이었다.", 0.003, 0),
			new Line("cer_baby", 25, 45, 2, l -> hasMoney(l), "친구 아이의 돌잔치에 갔다. 아이가 돌잡이로 마이크를 쥐자 다 같이 웃었다. | 친척 아이 돌잔치에 작은 옷 한 벌을 선물로 들고 갔다.", 0.004, 0),
			new Line("cer_holiday", 25, 70, 2, l -> hasMoney(l) && parents(l) && !had(l.getLifeId(), "par_live")
					&& (married(l) || owns(l, "INDEP") || owns(l, "HOUSE")), // 부모님과 같이 사는 미혼에겐 안 나옴 (11/30 윤아님 독립 기능)
					"{명절}에 선물 꾸러미와 용돈 봉투를 챙겨 부모님 댁에 갔다. | {명절}에 양손 가득 선물을 들고 부모님 댁 문을 두드렸다. | {명절}에 부모님 댁에 들러 봉투를 내밀었다. 사양하시는 손에 기어이 쥐여 드렸다.", 0.008, 0),
			new Line("cer_reunion", 30, 80, 2, l -> hasMoney(l), "동창 모임에 나가 회비를 냈다. 학창 시절 별명으로 서로를 부르다 밤이 깊었다. | 오랜만의 동창회에서 낯익은 얼굴들을 하나씩 알아봤다. | 학창 시절 친구들이 모여 밥을 먹으며 그동안 어떻게 살았는지 털어놓았다.", 0.003, 0),
			new Line("cer_kidschool", 30, 55, 2, l -> l.getChildCount() > 0 && hasMoney(l), "아이 학원비 고지서와 책값 영수증이 냉장고 문에 나란히 붙었다. | 새 학기를 맞아 아이 교복과 책을 장만하고 나니 지갑이 가벼워졌다. | 아이 수업료를 내는 날이면 가계부에 한숨이 같이 적혔다.", 0.02, 0),
			// 살림 지출 (12/11 한국 체감 값으로 어림: 중위 소득 약 2,900만 원 기준 - 치과 20만 · 냉장고 수리 35만 · TV 100만 · 배관 70만 · 지붕 170만 · 차 수리 70만 원 …)
			new Line("exp_dentist", 25, 80, 2, l -> hasMoney(l), "이가 욱신거려 치과 의자에 누웠다. 치료비를 듣고 또 한 번 욱신했다.", 0.007, 0),
			new Line("exp_appliance", 25, 85, 2, l -> hasMoney(l) && owns(l, "TV"), "냉장고가 멈춰 수리 기사를 불렀다. 출장비에 부품값까지 꽤 나왔다.", 0.012, 1965),
			new Line("exp_tv", 25, 85, 1, l -> hasMoney(l) && owns(l, "TV"), "텔레비전 화면이 까맣게 나간 채 켜지지 않았다. 목돈을 들여 새것을 들였다.", 0.035, 1970),
			new Line("exp_pipe", 28, 85, 1, l -> hasMoney(l) && !rural(l) && owns(l, "HOUSE"), "새벽에 배관이 터져 바닥이 물바다가 됐다. 수리비가 만만치 않았다.", 0.025, 0),
			new Line("exp_roof", 28, 85, 1, l -> hasMoney(l) && rural(l) && owns(l, "HOUSE"), "큰비가 오자 천장에서 물이 뚝뚝 샜다. 지붕을 새로 손보느라 목돈이 들었다.", 0.06, 0),
			new Line("exp_car", 30, 75, 1, l -> hasMoney(l) && owns(l, "CAR"), "차가 길 한가운데서 멈춰 섰다. 견인차를 불러 정비소에 맡겼다.", 0.025, 1980),
			new Line("exp_trip", 28, 70, 2, l -> hasMoney(l) && married(l), "형제네 식구들과 차를 나눠 타고 하룻밤 나들이를 다녀왔다.", 0.017, 1975),
			new Line("exp_parent_hosp", 35, 70, 2, l -> hasMoney(l) && parents(l), "부모님 병원비 청구서를 놓고 형제들과 머리를 맞댔다. 각자 사정대로 나눠 냈다.", 0.035, 0),
			new Line("exp_glasses", 45, 80, 1, l -> hasMoney(l), "신문 글씨가 자꾸 번져 보여 안경점에서 돋보기를 맞췄다.", 0.0025, 0),
			new Line("exp_cane", 72, 99, 1, l -> hasMoney(l), "계단을 오를 때마다 무릎이 시큰거렸다. 손에 맞는 지팡이를 하나 골랐다.", 0.001, 0),

			// ── 가족 ──
			new Line("fam_walk", 20, 90, 2, l -> married(l), "저녁상을 물린 뒤 배우자와 마주 앉아 그날 있었던 일을 하나씩 꺼내 놓았다."),
			new Line("fam_quarrel", 20, 80, 2, l -> married(l), "사소한 일로 배우자와 언성을 높였다. 다음 날 아침 먼저 따뜻한 차를 한 잔 건넸다."),
			new Line("fam_kid_school", 33, 60, 3, l -> l.getChildCount() > 0, "아이 학교 발표회에 갔다. 무대 위에서 손을 흔드는 아이를 향해 마주 손을 흔들었다."),
			new Line("fam_kid_sick", 22, 55, 2, l -> l.getChildCount() > 0, "아이 이마가 불덩이 같았다. 밤새 물수건을 갈아 주며 한숨도 자지 못했다."),
			new Line("fam_kid_laugh", 22, 55, 2, l -> l.getChildCount() > 0, "아이가 혼자 해냈다며 달려와 자랑했다. 온 식구가 함께 기뻐해 주었다."),
			new Line("fam_focus", 16, 90, 3, l -> focus(l, "FAMILY"), "미뤄 두었던 약속들을 먼저 챙겼다. 가족, 친구들과 둘러앉는 저녁이 늘었다."),
			new Line("fam_oldparents", 35, 65, 2, l -> parents(l), "오랜만에 뵌 부모님의 등이 부쩍 굽어 보였다. 집에 오는 길 내내 마음이 쓰였다."),
			new Line("fam_holiday", 13, 99, 3, ANY, "{명절}에 오랜만에 모여 앉은 식구들이 상 하나를 빙 둘러쌌다. 웃음소리가 밤늦게까지 이어졌다. | {명절}에 부엌에서 명절 음식을 함께 만들며 손이 바빴다. 맛보기로 집어 먹은 게 반이었다. | {명절}에 멀리 흩어져 살던 친척들이 한 집에 모였다. 부쩍 자란 아이들을 보며 서로 놀랐다. | {명절}에 현관에 신발이 가득 찼다. 오랜만에 집 안이 사람 소리로 북적였다. | {명절}에 음식 냄새가 골목까지 퍼졌다. 이웃들이 모여 음식을 한 접시씩 바꿔 먹었다. | {명절}에 떠들썩한 모임 대신 조용히 쉬었다. 창밖을 보며 지난 한 해를 되짚었다."),
			new Line("fam_friend", 20, 99, 2, ANY, "몇 해 연락이 끊겼던 친구에게서 불쑥 전화가 왔다. 한 시간을 넘게 떠들고서야 끊었다. | 길에서 우연히 옛 친구와 마주쳤다. 그 길로 찻집에 들어가 해가 질 때까지 이야기했다. | 오랜 친구와 둘이서 훌쩍 짧은 여행을 다녀왔다. 밤새 옛날이야기가 끊이지 않았다."),
			new Line("fam_sibling", 20, 80, 2, ANY, "형제와 크게 다투고 한동안 말도 섞지 않았다. 계절이 바뀔 무렵 먼저 전화를 걸었다."),
			new Line("fam_neighbor", 25, 95, 3, l -> l.getRelation() >= 45, "옆집 부엌에 며칠째 불이 꺼져 있었다. 국을 한 솥 더 끓여 냄비째 건넸다."),
			new Line("fam_neighbor2", 25, 95, 2, l -> l.getRelation() >= 45, "혼자 사는 이웃 노인의 집 앞을 지날 때마다 문을 두드려 안부를 물었다."),
			new Line("fam_babysit", 25, 75, 2, l -> l.getRelation() >= 50, "급한 일이 생긴 이웃의 아이를 하루 맡아 주었다. 저녁 무렵엔 아이가 무릎에서 잠들어 있었다."),
			new Line("fam_party", 16, 70, 2, l -> rural(l), "마을에 잔치가 열렸다. 모닥불 둘레에서 이웃들과 노래하고 춤추며 밤을 보냈다."),

			// ── 건강·쉼 ──
			new Line("hl_check", 30, 90, 2, l -> !rural(l) && l.getWealthClass() >= 3, "건강검진을 받았다. 결과지의 칸마다 정상이라는 글자가 찍혀 있었다."),
			new Line("hl_flu", 10, 90, 2, l -> l.getHealth() < 60, "독감에 걸려 일주일을 앓아누웠다. 입맛이 돌아온 날 죽 한 그릇을 다 비웠다."),
			new Line("hl_cold", 6, 90, 2, ANY, "기침이 멎지 않아 며칠 동안 이불을 머리끝까지 덮고 지냈다."),
			new Line("hl_heat", 15, 95, 2, ANY, "밤에도 기온이 내려가지 않았다. 선풍기 앞에서 뒤척이다 새벽을 맞은 날이 많았다.", 0, 2000),
			new Line("hl_exercise", 20, 90, 3, l -> focus(l, "HEALTH"), "알람 소리에 맞춰 일어나 동네를 한 바퀴 뛰는 습관이 붙었다."),
			new Line("hl_rest", 16, 99, 3, l -> focus(l, "REST"), "서두르지 않기로 했다. 낮잠도 자고 산책도 하며 느리게 한 해를 보냈다."),
			new Line("hl_gray", 38, 50, 2, ANY, "거울 앞에서 머리를 넘기다 하얗게 센 머리카락 한 올을 발견했다. 한참을 들여다보았다."),
			new Line("hl_eyes", 42, 55, 2, ANY, "작은 글씨를 읽으려고 책을 점점 멀리 들게 됐다. 결국 처음으로 돋보기를 걸쳤다."),

			// ── 살림 ──
			new Line("money_debt", 20, 90, 3, l -> l.getAssets() < 0, "빚 걱정에 잠이 얕아졌다. 누워서도 갚을 날짜를 손가락으로 셈했다."),
			new Line("money_save", 20, 70, 2, l -> l.getAssets() > 0 && l.getWealthClass() <= 3, "푼푼이 모은 돈으로 오래 벼르던 살림살이를 하나 들였다."),
			new Line("money_rent", 22, 70, 2, l -> !rural(l) && l.getAssets() < 0, "집주인이 월세를 올렸다. 장바구니에 담던 것을 하나씩 도로 내려놓았다."),
			new Line("money_market", 10, 99, 2, l -> rural(l), "장날이면 일찍 일어나 장터 구경을 나섰다. 살 게 없어도 한 바퀴는 돌았다."),

			// ── 노년 ──
			new Line("old_bday50", 50, 50, 3, ANY, "쉰 번째 생일 케이크에 초를 꽂다가 지나온 세월을 손가락으로 세어 보았다."),
			new Line("old_bday60", 60, 60, 3, ANY, "환갑날, 가족들이 잔칫상을 차려 주었다. 상 앞에 앉아 차례로 술잔을 받았다."),
			new Line("old_grand", 58, 120, 3, l -> l.getChildCount() > 0, "손주들이 들이닥쳐 조용하던 집이 순식간에 놀이터로 변했다."),
			new Line("old_grand2", 58, 120, 3, l -> l.getChildCount() > 0, "손주의 작은 손을 잡고 동네 한 바퀴를 천천히 돌았다. 가게 앞마다 멈춰 서야 했다."),
			new Line("old_knee", 60, 120, 2, l -> l.getHealth() < 50, "무릎이 쑤셔 계단 앞에서 한숨부터 나왔다."),
			new Line("old_walk", 60, 120, 2, l -> l.getHealth() >= 50, "아침 공기를 마시며 동네를 천천히 걸었다. 같은 시간에 마주치는 얼굴들과 눈인사를 나눴다."),
			new Line("old_memory", 65, 120, 2, l -> l.getKnowledge() < 50, "안경을 머리에 얹어 둔 채 안경을 찾아 집 안을 뒤지고 다녔다."),
			new Line("old_sharp", 65, 120, 2, l -> l.getKnowledge() >= 50, "날마다 걷고 책을 펼쳤다. 옛 친구들 전화번호를 아직 줄줄 외워 다들 혀를 내둘렀다."),
			new Line("old_center", 62, 95, 2, l -> !rural(l), "동네 노인 교실에 등록해 난생처음 악기를 잡아 보았다."),
			new Line("old_friend", 70, 120, 2, ANY, "오랜 친구의 부고가 날아들었다. 둘이 함께 찍은 빛바랜 사진을 꺼내 오래 바라보았다."),
			new Line("old_photo", 60, 120, 2, ANY, "서랍 깊숙한 곳에서 앨범을 꺼냈다. 사진 속 젊은 얼굴이 낯설었다."),
			new Line("old_thanks", 70, 120, 2, ANY, "살아온 날을 되짚다 보니 고마운 이름들이 하나씩 떠올랐다."),
			new Line("old_brain", 60, 120, 3, l -> focus(l, "BRAIN"), "아침마다 신문을 첫 장부터 끝까지 읽고 낱말 퍼즐 칸을 하나도 남기지 않았다."),
			new Line("old_retired", 55, 120, 2, l -> "RETIRED".equals(l.getJobStatus()), "출근할 곳이 없어지자 아침이 낯설었다. 텃밭에 채소를 심고 물 주는 시간을 기다렸다."),
			// 아흔·백 살 넘어서도 해마다 기록이 있게 (11/23: 100세가 넘으니 돈 줄만 남았음)
			new Line("old_100", 100, 100, 5, ANY, "백 번째 생일, 동네 사람들이 차례로 찾아와 손을 잡고 축하해 주었다."),
			new Line("old_alone", 92, 130, 2, ANY, "주소록을 넘기면 지운 이름이 더 많았다. 또래 가운데 남은 사람은 손에 꼽았다."),
			new Line("old_window", 90, 130, 2, ANY, "볕이 드는 오후면 창가 의자에 앉아 지나가는 사람들을 오래 바라보았다."),
			new Line("old_visit", 88, 130, 2, l -> l.getChildCount() > 0, "자녀들이 번갈아 찾아와 밥을 차리고 말벗이 되어 주었다."),
			new Line("old_nap", 90, 130, 2, ANY, "오후 볕 아래 깜빡 조는 시간이 길어졌다. 깨고 나면 꿈속 옛 동네가 한동안 눈에 선했다."),
			new Line("old_story", 90, 130, 2, l -> l.getChildCount() > 0, "찾아온 증손주를 무릎에 앉히고 아주 오래전 이야기를 들려주었다."),
			new Line("old_slow", 95, 130, 2, ANY, "서두를 일이 없었다. 차 한 잔을 천천히 식혀 마시며 하루를 보냈다."));

	// 세계 소식 (나라와 상관없이 그해 한 번, 5세 이상) - [연도, 문장]
	// 사실: 세계 인구는 유엔 세계인구전망 기준
	private static final Object[][] WORLD = {
			{ 1945, "전쟁이 끝났다는 소식이 라디오에서 흘러나왔다. 어른들이 거리로 몰려나와 서로를 끌어안았다." },
			{ 1957, "사람이 쏘아 올린 첫 인공위성이 지구를 돌고 있다는 소식에 어른들이 밤하늘을 올려다보았다." },
			{ 1960, "세계 인구가 30억 명에 이르렀다는 기사가 신문에 실렸다." },
			{ 1969, "사람이 달에 첫발을 내디뎠다는 소식에 온 동네가 떠들썩했다." },
			{ 1973, "기름값이 몇 배로 치솟으면서 장바구니 물가가 하루가 다르게 올랐다." },
			{ 1974, "세계 인구가 40억 명에 이르렀다는 소식이 전해졌다." },
			{ 1987, "세계 인구가 50억 명을 넘었다는 뉴스가 저녁 방송에 나왔다." },
			{ 1999, "세계 인구가 60억 명에 이르렀다는 뉴스가 세기말 소식들 틈에 끼어 있었다." },
			{ 2008, "미국에서 시작된 금융 위기가 세계로 번졌다. 회사들이 줄줄이 사람을 내보냈다." },
			{ 2011, "세계 인구가 70억 명을 넘어섰다는 뉴스가 나왔다." },
			{ 2020, "처음 보는 감염병이 세계로 번졌다. 마스크를 쓰고 사람을 덜 만나며 한 해를 버텼다." },
			{ 2022, "세계 인구가 80억 명을 넘었다는 소식이 전해졌다." },
			{ 2023, "기록적으로 뜨거운 한 해였다. 한낮에는 바깥일을 멈추고 그늘을 찾아 들어갔다." },
			{ 2025, "AI가 일터 곳곳에 들어오면서 사람이 하던 일의 모양이 빠르게 바뀌었다." } };

	// 나라별 대표 명절 (없으면 '새해 명절')
	private static final Map<String, String[]> HOLIDAY = Map.ofEntries(
			Map.entry("KOR", new String[] { "설날", "추석" }), Map.entry("PRK", new String[] { "설날", "추석" }),
			Map.entry("CHN", new String[] { "춘절", "중추절" }), Map.entry("TWN", new String[] { "춘절", "중추절" }),
			Map.entry("HKG", new String[] { "춘절", "중추절" }), Map.entry("MAC", new String[] { "춘절", "중추절" }),
			Map.entry("SGP", new String[] { "춘절" }),
			Map.entry("JPN", new String[] { "설", "오봉" }), Map.entry("MNG", new String[] { "차강사르" }),
			Map.entry("VNM", new String[] { "뗏", "중추절" }), Map.entry("THA", new String[] { "송끄란" }),
			Map.entry("LAO", new String[] { "삐마이" }), Map.entry("KHM", new String[] { "쫄츠남 트마이" }),
			Map.entry("MMR", new String[] { "띤잔" }), Map.entry("IND", new String[] { "디왈리", "홀리" }),
			Map.entry("NPL", new String[] { "다샤인", "티하르" }), Map.entry("LKA", new String[] { "새해 축제" }),
			Map.entry("BTN", new String[] { "로사르" }), Map.entry("PHL", new String[] { "크리스마스" }),
			Map.entry("TLS", new String[] { "크리스마스" }), Map.entry("ARM", new String[] { "새해" }),
			Map.entry("GEO", new String[] { "새해" }), Map.entry("CYP", new String[] { "부활절" }),
			Map.entry("ISR", new String[] { "유월절" }), Map.entry("IRN", new String[] { "노루즈" }),
			Map.entry("AFG", new String[] { "노루즈", "이드" }), Map.entry("TJK", new String[] { "노루즈" }),
			Map.entry("UZB", new String[] { "노루즈" }), Map.entry("KAZ", new String[] { "나우르즈" }),
			Map.entry("KGZ", new String[] { "노오루즈" }), Map.entry("TKM", new String[] { "노루즈" }),
			Map.entry("AZE", new String[] { "노루즈" }));
	// 그 밖에 이드(라마단을 마치는 명절)를 크게 쇠는 나라
	private static final Set<String> EID = Set.of("IDN", "MYS", "BRN", "BGD", "PAK", "MDV", "IRQ", "SAU", "ARE", "QAT",
			"KWT", "BHR", "OMN", "YEM", "JOR", "SYR", "PSE", "TUR", "LBN");

	private static String holiday(String cc, Random rnd) {
		String[] list = HOLIDAY.get(cc);
		if (list == null) {
			return EID.contains(cc) ? "이드 명절" : "새해 명절";
		}
		return list[rnd.nextInt(list.length)];
	}

	// 문장 틀 → 실제 문장. 틀에 ' | ' 로 여러 문장이 있으면 그 인생에서 쓴 횟수대로 돌려 씀 (같은 문장이 한 인생에 되풀이되지 않게, 11/25)
	//   시작 문장은 인생 번호로 섞어서 사람마다 다르게
	private static String textOf(Line line, LifeDTO life, int used, int age, Random rnd) {
		String[] v = line.text.split(" \\| ");
		String t = v[Math.floorMod(used + life.getLifeId(), v.length)];
		return parentWord(life, t.replace("{명절}", holiday(life.getCurrentCountry(), rnd)).replace("{나이}", String.valueOf(age)));
	}

	// 한 분만 살아 계시면 '부모님' → '어머니'·'아버지' (11/26 최종 점검: 아버지가 떠나신 뒤에도 '월급날 부모님께 용돈을 드렸다')
	//   두 분 다 계시거나 다 떠나셨으면 그대로, 남의 부모님('지인의 부모님')은 바꾸지 않음
	static String parentWord(LifeDTO l, String s) {
		if (s == null || !s.contains("부모님") || l.getOwns() == null) {
			return s;
		}
		boolean mGone = l.getOwns().contains("PAR-M-");
		boolean fGone = l.getOwns().contains("PAR-F-");
		if (mGone == fGone) {
			return s;
		}
		String who = mGone ? "아버지" : "어머니";
		String keep = "@@KEEP@@";
		return s.replace("지인의 부모님", keep)
				.replace("부모님이 ", who + "가 ").replace("부모님은 ", who + "는 ").replace("부모님을 ", who + "를 ")
				.replace("부모님과 ", who + "와 ").replace("부모님께서 ", who + "께서 ").replace("부모님", who)
				.replace(keep, "지인의 부모님");
	}

	// 인생마다 최근에 쓴 문장 (같은 문장이 해마다 반복되지 않게, 서버 메모리)
	// 시대 물건(era_)은 평생 한 번만
	private static final Map<Integer, Deque<String>> RECENT = new ConcurrentHashMap<>();
	private static final Map<Integer, Set<String>> ONCE = new ConcurrentHashMap<>();
	private static final int RECENT_SIZE = 14;
	// 평생 한 번만 나오는 줄
	// old_retired('출근할 곳이 없어지자 아침이 낯설었다'): 은퇴 뒤 처음 한 번만 (12/21 점검: 은퇴 30년 뒤까지 4번 나왔음)
	private static final Set<String> ONCE_IDS = Set.of("fam_maid", "fam_room", "fam_room1", "fam_clothes", "kid_academy", "kid_kinder",
			"old_retired");
	// 살림 지출(exp_)은 같은 일이 8년 안에 다시 나오지 않게 (TV가 몇 해마다 고장 나지 않게)
	private static final Map<Integer, Map<String, Integer>> LAST = new ConcurrentHashMap<>();
	private static final int EXP_GAP = 8;
	// 같은 일상 줄이 한 인생에 너무 자주 나오지 않게 (300번 돌려 보니 감기 12번 · 옛 친구 재회 10번이 나왔음)
	//   경조사(cer_)는 3년, 명절 줄은 제한 없음, 나머지는 7년 안에 다시 안 나옴
	//   (11/23 다시 300번: 7년 간격으로도 감기 8번 · 옛 친구 6번이 나와 간격을 늘리고 한 인생 횟수도 막음)
	//   경조사 4년 · 살림 지출 8년 · 명절 제한 없음 · 나머지 10년
	private static int gapOf(Line line) {
		if (line.id.startsWith("exp_")) {
			return EXP_GAP;
		}
		if (line.id.equals("fam_holiday")) {
			return 2; // 명절 줄은 2년마다까지 (11/25: 한 인생에 '이야기꽃' 10번)
		}
		return line.id.startsWith("cer_") ? 4 : 10;
	}

	// 한 인생에 같은 줄이 나오는 최대 횟수: 경조사 5번, 명절은 제한 없음, 나머지 3번 (감기·치과·옛 친구 재회 같은 줄)
	private static int capOf(Line line) {
		if (line.id.equals("fam_holiday")) {
			return 8; // 문장 6가지를 돌려 씀
		}
		return line.id.startsWith("cer_") ? 4 : 3;
	}
	private static final Map<Integer, Map<String, Integer>> COUNT = new ConcurrentHashMap<>();

	// 나이대별 일상 줄 수 (이벤트·진학 기록과 합쳐 한 해 4~5줄쯤)
	private static int wantLines(int age, Random rnd) {
		if (age <= 5) {
			return 3 + rnd.nextInt(2); // 3~4줄
		}
		if (age <= 18) {
			return 3 + rnd.nextInt(3); // 3~5줄
		}
		if (age <= 64) {
			return 2 + rnd.nextInt(3); // 2~4줄
		}
		return 2 + rnd.nextInt(2); // 2~3줄
	}

	// 그해 일상 문장 고르기
	// age: 방금 지나간 해의 나이, already: 그해 이미 기록된 사건 수 (많으면 일상은 덜 넣음)
	// 형제자매가 있어야 하는 줄 / 손아래 동생이 있어야 하는 줄
	private static final Set<String> SIB_IDS = Set.of("kid_dark", "kid_sibfight", "exp_trip", "exp_parent_hosp", "fam_sibling");
	private static final Set<String> YOUNGER_IDS = Set.of("noschool_care");

	static List<Story> year(LifeDTO life, int age, int already, Random rnd) {
		return year(life, age, already, rnd, 1, 1);
	}

	static List<Story> year(LifeDTO life, int age, int already, Random rnd, int sibs, int younger) {
		return year(life, age, already, rnd, sibs, younger, null);
	}

	static List<Story> year(LifeDTO life, int age, int already, Random rnd, int sibs, int younger, Kids kids) {
		int year = life.getBirthYear() + age;
		int want = Math.max(age <= 18 ? 2 : 1, wantLines(age, rnd) - already / 2); // 사건 2개당 일상 1줄 덜

		Deque<String> recent = RECENT.computeIfAbsent(life.getLifeId(), k -> new ArrayDeque<>());
		Set<String> once = ONCE.computeIfAbsent(life.getLifeId(), k -> ConcurrentHashMap.newKeySet());
		Map<String, Integer> last = LAST.computeIfAbsent(life.getLifeId(), k -> new ConcurrentHashMap<>());
		Map<String, Integer> count = COUNT.computeIfAbsent(life.getLifeId(), k -> new ConcurrentHashMap<>());
		List<Story> out = new ArrayList<>();

		// 세계 소식 (그해에 있으면 먼저, 5세 이상)
		if (age >= 5) {
			for (Object[] w : WORLD) {
				if ((int) w[0] == year) {
					out.add(new Story((String) w[1], 0));
				}
			}
		}

		List<Line> pool = new ArrayList<>();
		for (Line line : LINES) {
			if (age >= line.minAge && age <= line.maxAge && year >= line.fromYear
					&& !recent.contains(line.id) && !once.contains(line.id) && line.when.test(life)
					&& !(last.containsKey(line.id) && age - last.get(line.id) < gapOf(line))
					&& count.getOrDefault(line.id, 0) < capOf(line)
					&& !(sibs == 0 && SIB_IDS.contains(line.id)) && !(younger == 0 && YOUNGER_IDS.contains(line.id))
					&& kidOk(line.id, kids)) {
				pool.add(line);
			}
		}

		int picked = 0;
		while (picked < want && !pool.isEmpty()) {
			int total = 0;
			for (Line line : pool) {
				total += line.weight;
			}
			int pick = rnd.nextInt(total);
			Line chosen = pool.get(pool.size() - 1);
			for (Line line : pool) {
				pick -= line.weight;
				if (pick < 0) {
					chosen = line;
					break;
				}
			}
			pool.remove(chosen);
			// 같은 무리(cer_wedding / cer_wedding0 …)는 한 해에 하나만
			String group = chosen.id.replaceAll("\\d+$", "");
			pool.removeIf(l -> l.id.replaceAll("\\d+$", "").equals(group));

			String chosenText = textOf(chosen, life, count.getOrDefault(chosen.id, 0), age, rnd);
			if (kids != null && kids.ages.size() == 1) {
				chosenText = chosenText.replace("자녀들이 번갈아 찾아와", "자녀가 자주 찾아와"); // 외동인데 '자녀들이'
			}
			out.add(new Story(chosenText, chosen.cost, chosen.id));
			picked++;
			if (chosen.id.startsWith("era_") || chosen.id.equals("exp_glasses") || chosen.id.equals("exp_cane")
					|| chosen.id.equals("hl_eyes") || ONCE_IDS.contains(chosen.id)) {
				once.add(chosen.id);
			}
			// 돋보기는 '처음 썼다'와 '맞췄다' 중 한 번만
			if (chosen.id.equals("hl_eyes") || chosen.id.equals("exp_glasses")) {
				once.add("hl_eyes");
				once.add("exp_glasses");
				pool.removeIf(l -> l.id.equals("hl_eyes") || l.id.equals("exp_glasses"));
			}
			last.put(chosen.id, age);
			count.merge(chosen.id, 1, Integer::sum);
			recent.addLast(chosen.id);
			while (recent.size() > RECENT_SIZE) {
				recent.removeFirst();
			}
		}
		// 한 해에 기록이 한 줄도 없으면 나이가 건너뛴 것처럼 보임 (11/23: 횟수 제한을 넣은 뒤 50세 넘어 빈 해가 10%쯤 생겼음)
		//   → 그해 다른 기록이 없을 때만, 횟수·간격 제한을 풀고 가장 적게 나온 줄 하나 (바로 3년 안에 나온 줄은 빼고)
		if (picked == 0 && already == 0 && out.isEmpty()) {
			Line best = null;
			int bestN = Integer.MAX_VALUE;
			for (Line line : LINES) {
				if (age >= line.minAge && age <= line.maxAge && year >= line.fromYear && !once.contains(line.id) && line.when.test(life)
						&& line.cost == 0 && !(sibs == 0 && SIB_IDS.contains(line.id)) && !(younger == 0 && YOUNGER_IDS.contains(line.id))
						&& kidOk(line.id, kids) && !ONCE_IDS.contains(line.id)
						&& !(last.containsKey(line.id) && age - last.get(line.id) < 3)) {
					// 횟수 제한(capOf)이 남은 줄 먼저 (명절 줄은 제한이 없어 자연스럽게 채워짐), 다 찼으면 가장 적게 나온 줄
					//   (11/23 100명: 이 자리에서 '감기'·'옛 친구 재회'가 한 인생 5번까지 나왔음)
					int used = count.getOrDefault(line.id, 0);
					int n = (used >= capOf(line) ? 1000 : 0) + used * 10 + rnd.nextInt(10);
					if (n < bestN) {
						bestN = n;
						best = line;
					}
				}
			}
			if (best != null) {
				out.add(new Story(textOf(best, life, count.getOrDefault(best.id, 0), age, rnd), 0, best.id));
				last.put(best.id, age);
				count.merge(best.id, 1, Integer::sum);
			}
		}
		if (RECENT.size() > 5000) {
			RECENT.clear(); // 서버 메모리 보호 (오래 켜 두면 끝난 인생 기록이 쌓이므로)
			ONCE.clear();
			LAST.clear();
			COUNT.clear();
		}
		return out;
	}
}
