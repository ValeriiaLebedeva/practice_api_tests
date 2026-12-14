#!/bin/bash
# Quality gate: падаем, если покрытие API (условия Swagger Coverage) ниже порога.
# Использование: ./check-coverage.sh [порог в процентах] [файл с результатами]
THRESHOLD=${1:-50}
FILE=${2:-swagger-coverage-results.json}

if [ ! -f "$FILE" ]; then
  echo "Файл $FILE не найден: отчёт Swagger Coverage не построен"
  exit 1
fi

COVERED=$(jq '.conditionCounter.covered' "$FILE")
ALL=$(jq '.conditionCounter.all' "$FILE")
COVERAGE=$(jq -n --argjson c "$COVERED" --argjson a "$ALL" 'if $a == 0 then 0 else ($c * 10000 / $a | round / 100) end')

echo "Покрытие API: ${COVERAGE}% (${COVERED}/${ALL} условий), порог: ${THRESHOLD}%"

if [ -n "$GITHUB_STEP_SUMMARY" ]; then
  echo "### Swagger coverage: ${COVERAGE}% (${COVERED}/${ALL}), порог ${THRESHOLD}%" >> "$GITHUB_STEP_SUMMARY"
fi

if jq -n -e --argjson v "$COVERAGE" --argjson t "$THRESHOLD" '$v >= $t' > /dev/null; then
  echo "Quality gate пройден"
else
  echo "Quality gate НЕ пройден: покрытие ниже ${THRESHOLD}%"
  exit 1
fi
