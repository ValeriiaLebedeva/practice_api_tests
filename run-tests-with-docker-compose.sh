#!/bin/bash

# Настройка
IMAGE_NAME=nbank-tests
COMPOSE_FILE=infra/docker_compose/docker-compose.yml
NETWORK=nbank-network
TIMESTAMP=$(date +"%Y%m%d_%H%M")
TEST_OUTPUT_DIR=./test-output/$TIMESTAMP

echo ">>> Окружение: $COMPOSE_FILE, сеть: $NETWORK"

# Остановка окружения: сработает при любом выходе из скрипта (успех, ошибка, Ctrl+C)
cleanup() {
  echo ">>> Остановка окружения"
  docker compose -f "$COMPOSE_FILE" down
}
trap cleanup EXIT

# Ожидание, пока сервис начнёт отвечать (до 2 минут)
wait_for() {
  local url=$1
  local name=$2
  echo ">>> Ожидание: $name ($url)"
  for i in $(seq 1 60); do
    if curl -s -o /dev/null "$url"; then
      echo "    $name готов"
      return 0
    fi
    sleep 2
  done
  echo "Ошибка: $name не поднялся за 2 минуты"
  exit 1
}

echo ">>> Запуск окружения"
docker compose -f "$COMPOSE_FILE" up -d

wait_for http://localhost:4111 "бэкенд"
wait_for http://localhost:4444/status "Selenoid"

echo ">>> Сборка образа с тестами"
docker build -t "$IMAGE_NAME" . || { echo "Ошибка: не удалось собрать образ"; exit 1; }

# Запуск тестов профиля (api или ui) в контейнере внутри сети окружения
run_tests() {
  local profile=$1
  local out="$TEST_OUTPUT_DIR/$profile"
  mkdir -p "$out/logs" "$out/results" "$out/report"

  echo ">>> Запуск тестов: профиль $profile"
  docker run --rm \
    --network "$NETWORK" \
    -v "$out/logs":/app/logs \
    -v "$out/results":/app/target/surefire-reports \
    -v "$out/report":/app/target/site \
    -e TEST_PROFILE="$profile" \
    -e SERVER=http://backend:4111 \
    -e UIBASEURL=http://nginx \
    -e UIREMOTE=http://selenoid:4444/wd/hub \
    "$IMAGEd_NAME"
}

run_tests api
run_tests ui

echo ">>> Результаты: $TEST_OUTPUT_DIR"