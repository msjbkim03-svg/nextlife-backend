# 환승인생 서버 (Backend)

아시아 48개 나라의 실제 통계로 한 사람의 일생을 살아 보는 웹 게임의 서버입니다. [www.nextlife.now](https://www.nextlife.now)에 배포했고, 지금은 상용화를 준비하고 있습니다. 제 개인 고도화(로그인 토큰, 채팅)를 팀원들의 고도화와 합친 버전입니다. 이 문서는 제가(김민승) 만든 기능을 중심으로 정리했습니다.

- **배포 주소**: https://www.nextlife.now
- **화면 저장소**: https://github.com/msjbkim03-svg/nextlife-frontend

> **커밋 작성자 안내**: 이 저장소에서 `재영`으로 표시된 커밋은 모두 제가(김민승) 작성했습니다.

## 프로젝트 정보

| 항목 | 내용 |
|---|---|
| 기간 | 2026.11.16 ~ 12.09 (한국정보교육원 2차 팀 프로젝트), 이후 각자 고도화해서 합침 |
| 담당 | 3명 팀에서 요구사항 43개 중 21개 |
| 서버 | Java 21, Spring Boot 4, MyBatis, WebSocket (STOMP), JWT |
| DB | Oracle, Redis |
| 수상 | 한국정보교육원 프로젝트 최우수상 |

## 내가 만든 기능

| 인생 전시회 | 마을 채팅 |
|---|---|
| <img src="docs/exhibition.jpg" width="400" alt="인생 전시회 목록"> | <img src="docs/village.png" width="400" alt="마을 채팅"> |

| 코스튬 상점 | 로그인 |
|---|---|
| <img src="docs/costume.png" width="400" alt="코스튬 상점"> | <img src="docs/login.png" width="400" alt="로그인"> |

| 기능 | 내용 | 패키지 |
|---|---|---|
| 회원 | 가입, 로그인, 구글 로그인, reCAPTCHA, 이메일 인증번호, 마이페이지 | `member` |
| 로그인 토큰 | Access 30분 + Refresh 14일, 토큰 교체와 재사용 감지, 로그아웃한 토큰 차단 | `auth` |
| 마을 채팅 | 접속자 명단, 구독 권한 검사, 3초 도배 제한, 금칙어, 서버 사이 방송 | `chat` |
| 인생 전시회 | 전시 열기, 꽃, 방명록, 하루 한 번만 세는 조회수 | `memorial` |
| 코스튬 상점 | 사는 나라의 1인당 GDP에 맞춘 가격, 구매, 착용 | `costume` |
| 퀘스트 | 태어난 직후 1~3개 저장 | `quest` |
| 관리자 | 회원 관리, 채팅·금칙어 관리 | `admin` |

인생 엔진과 이벤트, 결과, 배포 자동화는 팀원이 만들었습니다.

## 문제와 해결

| 문제 | 해결 |
|---|---|
| 서버를 2대로 늘리면 채팅 접속자 명단이 갈라짐 | 명단을 Redis로 옮기고 Pub/Sub으로 방송 |
| 서버가 갑자기 꺼지면 그 서버의 접속자가 명단에 남음 | 서버마다 10초 간격으로 생존 신호를 남기고, 신호가 끊긴 서버의 접속자는 정리 |
| 이미 쓴 Refresh 토큰이 다시 오면 도난일 수 있음 | 교체하고 10초가 지난 뒤에 다시 오면 그 회원의 Refresh 토큰을 모두 삭제 |
| JWT는 로그아웃해도 만료될 때까지 쓸 수 있음 | 로그아웃한 토큰의 SHA-256 값을 Redis에 남은 시간만큼 적어 두고 차단 |
| nginx 뒤에서는 접속자 IP가 모두 같게 보여 로그인 실패 제한이 어긋남 | `server.forward-headers-strategy` 설정으로 실제 IP 사용 |
| 구매 버튼을 연달아 누르면 잔액이 음수가 될 수 있음 | `UPDATE … WHERE ASSETS >= 가격` 한 문장으로 확인과 차감을 함께 처리 |
| 인증번호 기능으로 가입된 이메일인지 알아낼 수 있음 | 가입 여부와 관계없이 같은 안내를 하고, 메일은 따로 보냄 |

## 테스트

JUnit 테스트 48개 중 47개를 작성했습니다. 토큰 교체와 재사용 감지, Redis 채팅 명단과 방송, 구독 권한, 인증번호 횟수 제한을 확인합니다.

```bash
./mvnw test
```

## 실행 방법

- 준비: Java 21, Oracle, Redis
- `sql/` 폴더에는 기능을 추가할 때 쓴 스크립트만 있고, 전체 테이블 생성 스크립트는 없습니다.
- `src/main/resources/application-secret.properties` (저장소에 없음)에 DB 접속 정보, JWT 비밀 키, Gemini API 키, 구글 로그인, reCAPTCHA, 메일 계정을 넣습니다.
- `./mvnw spring-boot:run`

## 데이터 출처

UN World Population Prospects 2024 (CC BY 3.0 IGO), World Bank WDI (CC BY 4.0), UCDP/PRIO (CC BY 4.0), Gapminder (CC BY 4.0)

기획 참고: [80억 분의 1 (1in8b.life)](https://1in8b.life)
