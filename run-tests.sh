#!/bin/bash

# Настройка
IMAGE_NAME=nbank-tests
TEST_PROFILE=${1:-api} # аргумент запуска
TIMESTAMP=$(date +"%Y%m%d_%H%M")
TEST_OUTPUT_DIR=./test-output/$TIMESTAMP

# Адреса окружения. Можно переопределить при запуске, например:
#   API_URL=http://192.168.0.143:4111 ./run-tests.sh api
# Внутри контейнера localhost - это сам контейнер, поэтому до стенда на вашем компьютере
# достаём через host.docker.internal.
API_URL=${API_URL:-http://host.docker.internal:4111}
UI_URL=${UI_URL:-http://host.docker.internal:3000}
UI_REMOTE=${UI_REMOTE:-http://host.docker.internal:4444/wd/hub}

# Собираем Docker образ
echo ">>> Сборка тестов запущена"
docker build -t $IMAGE_NAME .

mkdir -p "$TEST_OUTPUT_DIR/logs"
mkdir -p "$TEST_OUTPUT_DIR/results"
mkdir -p "$TEST_OUTPUT_DIR/report"

# Запуск Docker контейнера
echo ">>> Тесты запущены (SERVER=$API_URL, UIBASEURL=$UI_URL, UIREMOTE=$UI_REMOTE)"
docker run --rm \
  --add-host=host.docker.internal:host-gateway \
  -v "$TEST_OUTPUT_DIR/logs":/app/logs \
  -v "$TEST_OUTPUT_DIR/results":/app/target/surefire-reports \
  -v "$TEST_OUTPUT_DIR/report":/app/target/site \
  -e TEST_PROFILE="$TEST_PROFILE" \
  -e SERVER="$API_URL" \
  -e UIBASEURL="$UI_URL" \
  -e UIREMOTE="$UI_REMOTE" \
$IMAGE_NAME

# Вывод итогов
echo ">>> Тесты завершены"
echo "Лог файл: $TEST_OUTPUT_DIR/logs/run.log"
echo "Результаты тестов: $TEST_OUTPUT_DIR/results"
echo "Репорт: $TEST_OUTPUT_DIR/report"