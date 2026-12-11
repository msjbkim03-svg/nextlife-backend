package com.example.demo.engine;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

// C03·C06 나라 기본값 (12/11 고도화: 원작 COUNTRY_TAB 대신 공개 통계로 직접 만든 값)
//   - 파일: resources/data/country_base.txt  (한 줄 = "나라,지역,지니,지니 출처,남녀 기대수명 차이,5~14세 사망 비율")
//   - 지역: 세계은행 지역 분류 (eap · sa · eca · mena), 아프가니스탄·파키스탄은 2023년 전 분류(남아시아) 유지
//   - 지니: 세계은행 Gini index (SI.POV.GINI, CC BY 4.0) 가장 최근 값, 없는 나라는 같은 지역 중간값
//   - 남녀 기대수명 차이 · 5~14세 사망 비율: UN WPP 2024 생명표에서 계산 (1950~2023 평균, CC BY 3.0 IGO)
//   - 고소득국(hi)은 파일에 없음: EngineService.groupOf 가 그해 1인당 GDP로 판단
public final class CountryBase {

	private static final String FILE = "/data/country_base.txt";
	private static final Map<String, String> REGION = new HashMap<>();
	private static final Map<String, double[]> NUM = new HashMap<>(); // 0 남녀 차이, 1 지니, 2 5~14세 비율

	static {
		load();
	}

	private CountryBase() {
	}

	private static void load() {
		try (InputStream in = CountryBase.class.getResourceAsStream(FILE)) {
			if (in == null) {
				System.out.println("[CountryBase] " + FILE + " 없음 → 기본값만 씀");
				return;
			}
			BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			String line;
			while ((line = br.readLine()) != null) {
				if (line.isBlank() || line.startsWith("#")) {
					continue;
				}
				String[] a = line.trim().split(",");
				if (a.length < 6) {
					continue;
				}
				REGION.put(a[0], a[1]);
				NUM.put(a[0], new double[] { Double.parseDouble(a[4]), Double.parseDouble(a[2]), Double.parseDouble(a[5]) });
			}
			System.out.println("[CountryBase] 나라 기본값 " + NUM.size() + "개 읽음");
		} catch (Exception e) {
			System.out.println("[CountryBase] 읽기 실패 → 기본값만 씀: " + e.getMessage());
		}
	}

	// 세계은행 지역 (eap · sa · eca · mena), 없으면 null
	public static String region(String cc) {
		return cc == null ? null : REGION.get(cc);
	}

	// 여자 기대수명 - 남자 기대수명 (년), 없으면 5
	public static double sexGap(String cc) {
		double[] d = cc == null ? null : NUM.get(cc);
		return d == null ? 5 : d[0];
	}

	// 지니계수 0~1, 없으면 0.35
	public static double gini(String cc) {
		double[] d = cc == null ? null : NUM.get(cc);
		return d == null ? 0.35 : d[1];
	}

	// 5~14세 10년 사망 확률 ÷ 5세 미만 사망 확률, 없으면 0.2
	public static double r514(String cc) {
		double[] d = cc == null ? null : NUM.get(cc);
		return d == null ? 0.2 : d[2];
	}
}
