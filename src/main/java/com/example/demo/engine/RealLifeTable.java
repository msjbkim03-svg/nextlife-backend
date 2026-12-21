package com.example.demo.engine;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

// C07 사망 판정 재보정 (12/11 고도화): UN WPP 2024 실제 단일 나이 생명표
//   - 예전: 기대수명·영아/5세 미만 사망률 3개에 맞춰 공식으로 나이별 사망 확률을 만듦 (모델 생명표)
//   - 지금: 그 나라·성별·연도의 실제 나이별 사망 확률(qx)을 그대로 씀
//   - 파일: resources/data/wpp_lifetable.txt  (한 줄 = "나라,성별,연도,q0 q1 ... q100", 1950~2020 5년마다 + 2023 (+ 예측 2025~2100))
//   - 연도 사이는 앞뒤 표를 선형으로 섞고, 표가 없는 나라·연도는 null → EngineService 가 예전 모델로 대신함
//   - 100세 이상: WPP 는 한 칸으로 묶여 있어 99세 값에서 해마다 8%씩 올려 110세까지 이음 (최대 0.9, 110세 = 1)
//   - 출처 표기: UN DESA Population Division, World Population Prospects 2024 (CC BY 3.0 IGO)
public final class RealLifeTable {

	private static final String FILE = "/data/wpp_lifetable.txt";
	// 나라 + 성별 → (연도 → q[0..110])
	private static final Map<String, TreeMap<Integer, double[]>> TABLE = new HashMap<>();
	private static final Map<String, double[]> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

	static {
		load();
	}

	private RealLifeTable() {
	}

	private static void load() {
		try (InputStream in = RealLifeTable.class.getResourceAsStream(FILE)) {
			if (in == null) {
				System.out.println("[RealLifeTable] " + FILE + " 없음 → 모델 생명표만 씀");
				return;
			}
			BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			String line;
			int rows = 0;
			while ((line = br.readLine()) != null) {
				if (line.isBlank() || line.startsWith("#")) {
					continue;
				}
				String[] p = line.split(",", 4);
				if (p.length < 4) {
					continue;
				}
				String[] qs = p[3].trim().split(" ");
				if (qs.length < 101) {
					continue;
				}
				double[] q = new double[111];
				for (int a = 0; a < 100; a++) {
					q[a] = Double.parseDouble(qs[a]);
				}
				for (int a = 100; a < 110; a++) {
					q[a] = Math.min(0.9, q[99] * Math.pow(1.08, a - 99));
				}
				q[110] = 1;
				TABLE.computeIfAbsent(p[0] + p[1], k -> new TreeMap<>()).put(Integer.parseInt(p[2]), q);
				rows++;
			}
			System.out.println("[RealLifeTable] 실제 생명표 " + rows + "개 (나라·성별·연도) 읽음");
		} catch (Exception e) {
			System.out.println("[RealLifeTable] 읽기 실패 → 모델 생명표만 씀: " + e.getMessage());
		}
	}

	// 이 나라·성별에 실제 표가 있는지
	public static boolean has(String cc, String gender) {
		return cc != null && TABLE.containsKey(cc + sexOf(gender));
	}

	// 그해(달력 연도) 나이별 사망 확률 q[0..110], 없으면 null
	public static double[] table(String cc, String gender, int year) {
		if (!has(cc, gender)) {
			return null;
		}
		String key = cc + sexOf(gender) + year;
		double[] hit = CACHE.get(key);
		if (hit != null) {
			return hit;
		}
		TreeMap<Integer, double[]> byYear = TABLE.get(cc + sexOf(gender));
		Map.Entry<Integer, double[]> lo = byYear.floorEntry(year);
		Map.Entry<Integer, double[]> hi = byYear.ceilingEntry(year);
		double[] q;
		if (lo == null) {
			q = hi.getValue();               // 1950년보다 앞: 가장 이른 표
		} else if (hi == null || lo.getKey().equals(hi.getKey())) {
			q = lo.getValue();               // 마지막 표보다 뒤 또는 딱 맞는 해
		} else {
			double w = (year - lo.getKey()) / (double) (hi.getKey() - lo.getKey());
			q = new double[111];
			for (int a = 0; a <= 110; a++) {
				q[a] = lo.getValue()[a] * (1 - w) + hi.getValue()[a] * w;
			}
		}
		CACHE.put(key, q);
		return q;
	}

	// 한 나이의 사망 확률, 없으면 null
	public static Double q(String cc, String gender, int year, int age) {
		double[] t = table(cc, gender, year);
		return t == null ? null : t[Math.max(0, Math.min(110, age))];
	}

	// 이 세대 기대수명 (12/11 결과 화면 비교용): 0세는 태어난 해 표, 40세는 태어난 해+40년 표 … 처럼
	//   살아가는 해마다 그해 나이별 사망 확률을 이어 붙여 계산 (엔진 사망 판정과 같은 기준), 없으면 null
	//   table() 캐시를 쓰지 않음 (연도가 많아 캐시가 커지지 않게)
	public static Double cohortLe(String cc, String gender, int birthYear) {
		if (!has(cc, gender)) {
			return null;
		}
		TreeMap<Integer, double[]> byYear = TABLE.get(cc + sexOf(gender));
		double alive = 1, years = 0;
		for (int a = 0; a <= 110; a++) {
			int y = birthYear + a;
			Map.Entry<Integer, double[]> lo = byYear.floorEntry(y);
			Map.Entry<Integer, double[]> hi = byYear.ceilingEntry(y);
			double q;
			if (lo == null) {
				q = hi.getValue()[a];
			} else if (hi == null || lo.getKey().equals(hi.getKey())) {
				q = lo.getValue()[a];
			} else {
				double w = (y - lo.getKey()) / (double) (hi.getKey() - lo.getKey());
				q = lo.getValue()[a] * (1 - w) + hi.getValue()[a] * w;
			}
			double dead = alive * q;
			years += alive - (a == 0 ? 0.85 : 0.5) * dead; // 0세에 죽는 아기는 대부분 첫 몇 달 안 (compare.py e0 와 같음)
			alive -= dead;
		}
		return years;
	}

	private static String sexOf(String gender) {
		return "F".equals(gender) ? "F" : "M";
	}
}
