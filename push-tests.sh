#!/bin/bash
set -e

# Настройка
DOCKERHUB_USERNAME=leradipress
IMAGE_NAME=nbank-tests
TAG=${1:-latest}

# Токен берём из .env (файл в .gitignore)
if [ -f .env ]; then
  set -a
  source .env
  set +a
fi

if [ -z "$DOCKERHUB_TOKEN" ]; then
  echo "Ошибка: не задан DOCKERHUB_TOKEN (проверьте файл .env)"
  exit 1
fi

# Вход в Docker Hub по токену
echo ">>> Вход в Docker Hub как $DOCKERHUB_USERNAME"
echo "$DOCKERHUB_TOKEN" | docker login -u "$DOCKERHUB_USERNAME" --password-stdin

# Имя образа для Docker Hub: <логин>/<образ>:<тег>
REMOTE_IMAGE="$DOCKERHUB_USERNAME/$IMAGE_NAME:$TAG"

echo ">>> Тегирование: $IMAGE_NAME -> $REMOTE_IMAGE"
docker tag "$IMAGE_NAME" "$REMOTE_IMAGE"

echo ">>> Пуш образа $REMOTE_IMAGE"
docker push "$REMOTE_IMAGE"

echo ">>> Готово. Образ опубликован: https://hub.docker.com/r/$DOCKERHUB_USERNAME/$IMAGE_NAME"
echo "Скачать образ:"
echo "  docker pull $REMOTE_IMAGE"