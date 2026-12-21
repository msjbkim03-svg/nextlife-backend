package com.example.demo.commons;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

// 비회원 인생 열쇠(guestToken)를 주소 뒤(?guestToken=...) 대신 X-Guest-Token 헤더로 받기 (12/18)
//   주소에 열쇠가 있으면 nginx 접속 기록·브라우저 방문 기록에 그대로 남음
//   → 그걸 본 사람이 남의 비회원 인생을 이어서 조작할 수 있음
// 컴퓨터 생각 순서
//   1. 화면(api.js)이 params 의 guestToken 을 빼서 X-Guest-Token 헤더에 담아 보냄
//   2. 요청이 컨트롤러에 가기 전에 이 필터가 먼저 받음
//   3. 헤더에 열쇠가 있고 주소에는 없으면 → "주소에 guestToken 이 있는 것처럼" 보이게 감싸서 넘김
//   4. 그래서 컨트롤러의 @RequestParam guestToken 코드는 하나도 안 바꿔도 됨 (주소로 보내는 예전 방식도 계속 됨)
@Component
public class GuestTokenHeaderFilter extends OncePerRequestFilter {

	static final String HEADER = "X-Guest-Token";
	static final String PARAM = "guestToken";

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String token = request.getHeader(HEADER);
		if (token == null || token.isBlank() || request.getParameter(PARAM) != null) {
			chain.doFilter(request, response); // 헤더가 없거나 주소에 이미 있으면 그대로
			return;
		}
		chain.doFilter(new HttpServletRequestWrapper(request) {
			@Override
			public String getParameter(String name) {
				return PARAM.equals(name) ? token : super.getParameter(name);
			}

			@Override
			public String[] getParameterValues(String name) {
				return PARAM.equals(name) ? new String[] { token } : super.getParameterValues(name);
			}

			@Override
			public Map<String, String[]> getParameterMap() {
				Map<String, String[]> map = new HashMap<>(super.getParameterMap());
				map.put(PARAM, new String[] { token });
				return Collections.unmodifiableMap(map);
			}

			@Override
			public Enumeration<String> getParameterNames() {
				return Collections.enumeration(getParameterMap().keySet());
			}
		}, response);
	}
}
