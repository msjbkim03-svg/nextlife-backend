-- R02 한 자녀 정책 역사 이벤트 문장 (2026-12-21)
-- 2005년에 '정부가 한 자녀 정책을 시행하면서'로 나와, 그해 처음 시행한 것처럼 읽힘 (실제 시행 1979~80년)
-- 1) 먼저 확인 (나오는 줄 수를 봐 두기)
SELECT EVENT_ID, BASE_TEXT FROM GAME_EVENT WHERE BASE_TEXT LIKE '%한 자녀 정책을 시행%';

-- 2) 문장만 바꾸기 (위에서 나온 줄 수만큼 업데이트되면 정상)
UPDATE GAME_EVENT
   SET BASE_TEXT = REPLACE(BASE_TEXT, '정부가 한 자녀 정책을 시행하면서', '정부의 한 자녀 정책이 이어지면서')
 WHERE BASE_TEXT LIKE '%정부가 한 자녀 정책을 시행하면서%';

COMMIT;
