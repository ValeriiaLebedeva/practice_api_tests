#!/bin/bash
# Пять прогонов API + UI подряд с накоплением истории Allure.
# Перед запуском должны быть подняты контейнеры (infra/docker_compose/restart_docker.sh).
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
HISTORY=.allure-history

for i in 1 2 3 4 5; do
  echo "=== Прогон $i ==="
  ./mvnw clean test -P api -DbackendVersion=preprod_version
  ./mvnw test -P ui -DbackendVersion=preprod_version -DuiBaseUrl=http://nginx

  # положить историю прошлых прогонов в результаты
  if [ -d "$HISTORY" ]; then
    mkdir -p target/allure-results/history
    cp -R "$HISTORY"/. target/allure-results/history/
  fi

  ./mvnw allure:report

  # сохранить историю этого отчёта для следующего прогона
  rm -rf "$HISTORY"
  cp -R target/site/allure-maven-plugin/history "$HISTORY"
done

./mvnw allure:serve
