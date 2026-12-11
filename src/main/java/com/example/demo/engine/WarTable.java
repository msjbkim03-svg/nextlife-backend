package com.example.demo.engine;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

// C10 전쟁 연표 (12/11 고도화: 원작 ERA_WAR 대신 UCDP/PRIO 무력분쟁 자료로 직접 만든 연표)
//   - 파일: resources/data/war_years.txt  (한 줄 = "나라,연도,강도,전쟁 코드")
//   - 강도 2 = 전쟁 (그해 전투 사망 1,000명 이상), 1 = 분쟁 (25~999명)
//   - 1946~2025: UCDP/PRIO Armed Conflict Dataset v26.1 (CC BY 4.0), 1937~1945: 역사적 사실로 직접 적음
//   - 한 전쟁 = 같은 코드의 전쟁(강도 2) 해들을 이어 붙인 것 (3년 이내 소강기는 이어진 것으로 봄, 예: 아프가니스탄 2002~2004)
public final class WarTable {

	public static final int LAST_YEAR = 2025; // 자료의 마지막 해: 이때까지 이어진 전쟁은 '끝' 소식 없음

	private static final String FILE = "/data/war_years.txt";
	// 나라 → (연도 → { 강도, 코드 })
	private static final Map<String, TreeMap<Integer, String[]>> YEARS = new HashMap<>();
	// 나라 → 전쟁 목록 { 코드, 시작, 끝 }
	private static final Map<String, List<String[]>> WARS = new HashMap<>();

	static {
		load();
	}

	private WarTable() {
	}

	private static void load() {
		try (InputStream in = WarTable.class.getResourceAsStream(FILE)) {
			if (in == null) {
				System.out.println("[WarTable] " + FILE + " 없음 → 전쟁 소식 없음");
				return;
			}
			BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			String line;
			int rows = 0;
			while ((line = br.readLine()) != null) {
				if (line.isBlank() || line.startsWith("#")) {
					continue;
				}
				String[] a = line.trim().split(",");
				if (a.length < 4) {
					continue;
				}
				YEARS.computeIfAbsent(a[0], k -> new TreeMap<>()).put(Integer.parseInt(a[1]), new String[] { a[2], a[3] });
				rows++;
			}
			// 같은 코드의 전쟁 해들을 하나의 전쟁으로 묶음
			for (Map.Entry<String, TreeMap<Integer, String[]>> e : YEARS.entrySet()) {
				Map<String, int[]> open = new HashMap<>();
				List<String[]> list = new ArrayList<>();
				for (Map.Entry<Integer, String[]> y : e.getValue().entrySet()) {
					if (!"2".equals(y.getValue()[0])) {
						continue;
					}
					String code = y.getValue()[1];
					int[] run = open.get(code);
					if (run != null && y.getKey() - run[1] <= 4) {
						run[1] = y.getKey();
					} else {
						if (run != null) {
							list.add(new String[] { code, String.valueOf(run[0]), String.valueOf(run[1]) });
						}
						open.put(code, new int[] { y.getKey(), y.getKey() });
					}
				}
				for (Map.Entry<String, int[]> o : open.entrySet()) {
					list.add(new String[] { o.getKey(), String.valueOf(o.getValue()[0]), String.valueOf(o.getValue()[1]) });
				}
				WARS.put(e.getKey(), list);
			}
			System.out.println("[WarTable] 전쟁 연표 " + rows + "줄 읽음");
		} catch (Exception e) {
			System.out.println("[WarTable] 읽기 실패 → 전쟁 소식 없음: " + e.getMessage());
		}
	}

	// 그 나라·그해 강도 (2 전쟁, 1 분쟁, 0 없음)
	public static int level(String cc, int year) {
		TreeMap<Integer, String[]> m = cc == null ? null : YEARS.get(cc);
		String[] v = m == null ? null : m.get(year);
		return v == null ? 0 : Integer.parseInt(v[0]);
	}

	// 그해가 들어 있는 전쟁 { 코드, 시작, 끝 }, 없으면 null (여럿이면 늦게 시작한 쪽)
	public static String[] warAt(String cc, int year) {
		List<String[]> list = cc == null ? null : WARS.get(cc);
		if (list == null) {
			return null;
		}
		String[] best = null;
		for (String[] w : list) {
			int from = Integer.parseInt(w[1]);
			int to = Integer.parseInt(w[2]);
			if (year >= from && year <= to && (best == null || from > Integer.parseInt(best[1]))) {
				best = w;
			}
		}
		return best;
	}
}
