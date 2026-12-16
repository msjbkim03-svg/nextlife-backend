#!/bin/bash
# 무중단 배포 (blue 8081 / green 8082 번갈아 사용)
# 1) 새 버전 컨테이너를 쉬고 있는 자리에 띄움
# 2) readiness 응답이 오면 nginx 연결을 새 컨테이너로 전환 (reload는 처리 중인 요청을 끊지 않음)
# 3) 이전 컨테이너 종료
set -e
cd ~/app

UPSTREAM=/etc/nginx/conf.d/lifeproject-upstream.conf
IMAGE=lifeproject:$(date +%Y%m%d%H%M%S)

# 지금 nginx가 연결 중인 자리 확인
if grep -q "127.0.0.1:8081" "$UPSTREAM"; then
  CUR=blue;   NEW=green; NEW_PORT=8082
elif grep -q "127.0.0.1:8082" "$UPSTREAM"; then
  CUR=green;  NEW=blue;  NEW_PORT=8081
else
  CUR=legacy; NEW=blue;  NEW_PORT=8081   # 첫 전환: nohup으로 띄운 기존 jar(8080)
fi
echo "[DEPLOY] 현재=$CUR -> 새 컨테이너=$NEW($NEW_PORT)"

# 1) 이미지 빌드 후 새 컨테이너 실행
docker build -t "$IMAGE" .
docker rm -f "lifeproject-$NEW" 2>/dev/null || true
docker run -d --name "lifeproject-$NEW" \
  -p "127.0.0.1:$NEW_PORT:8080" \
  -m 1280m -e JAVA_TOOL_OPTIONS="-Xmx768m" \
  -e LOGGING_FILE_NAME="/var/log/lifeproject/app-$NEW.log" \
  -v /var/log/lifeproject:/var/log/lifeproject \
  --restart unless-stopped \
  "$IMAGE"

# 2) 새 컨테이너 준비 확인 (최대 120초)
READY=no
for i in $(seq 1 60); do
  if curl -sf "http://127.0.0.1:$NEW_PORT/actuator/health/readiness" > /dev/null; then
    READY=yes; break
  fi
  sleep 2
done
if [ "$READY" != yes ]; then
  echo "[DEPLOY] 새 컨테이너 준비 실패 -> 전환하지 않고 기존 서버 유지"
  docker logs --tail 50 "lifeproject-$NEW" || true
  docker rm -f "lifeproject-$NEW" || true
  docker rmi "$IMAGE" || true
  exit 1
fi
echo "[DEPLOY] 새 컨테이너 준비 완료 (${i}번째 확인)"

# 3) nginx 연결 전환
echo "upstream lifeproject { server 127.0.0.1:$NEW_PORT; }" | sudo tee "$UPSTREAM" > /dev/null
sudo nginx -t
sudo systemctl reload nginx
echo "[DEPLOY] nginx 전환 완료 -> $NEW_PORT"
sleep 10   # 이전 서버가 처리 중이던 요청 마무리

# 4) 이전 서버 종료
if [ "$CUR" = legacy ]; then
  sudo pkill -f '[L]ifeProject.*\.jar' || true
else
  OLD_IMAGE=$(docker inspect -f '{{.Config.Image}}' "lifeproject-$CUR" 2>/dev/null || true)
  docker stop -t 30 "lifeproject-$CUR" || true
  docker rm "lifeproject-$CUR" || true
  [ -n "$OLD_IMAGE" ] && docker rmi "$OLD_IMAGE" || true
fi
echo "[DEPLOY] 완료: $NEW 실행 중"