# базовый докер образ
# каждый раз с нуля строить базовый образ (java, mvn, git)
# голый докер образ и устанавлить java, maven
# ЕСЛИ МОЖНО СОЗДАТЬ ОБРАЗ ПОВЕРХ ДРУГОГО ОБРАЗА, ГДЕ ВСЕ УЖЕ УСТАНОВЛЕНО
# МАРКЕТПЛЕЙС ВСЕХ ДОКЕР ОБРАЗОВ - docker hub
FROM maven:3.9.9-eclipse-temurin-21

# Дефолтные значения аргументов
ARG TEST_PROFILE=api
# имена переменных совпадают с ключами Config: server -> SERVER, uiBaseUrl -> UIBASEURL, uiRemote -> UIREMOTE
# значения по умолчанию рассчитаны на стенд на компьютере с Docker Desktop; run-tests.sh передаёт свои через -e
ARG SERVER=http://host.docker.internal:4111
ARG UIBASEURL=http://host.docker.internal:3000
ARG UIREMOTE=http://host.docker.internal:4444/wd/hub

# Переменные окружения для контейнера
ENV TEST_PROFILE=${TEST_PROFILE}
ENV SERVER=${SERVER}
ENV UIBASEURL=${UIBASEURL}
ENV UIREMOTE=${UIREMOTE}

# работаем из папки /app
WORKDIR /app

# копируем помник
COPY pom.xml .

# загружаем зависимости и кешируем
RUN mvn dependency:go-offline

# копируем весь проект
COPY . .

# теперь внутри есть зависимости, есть весь проект и мы готовы запускать тесты

USER root

# mvn test -P api
# mvn -DskipTests=true surfire-report:report
# лог выводился не в консаль, а в файл
# bash file
CMD /bin/bash -c " \
    mkdir -p /app/logs ; \
    { \
    echo '>>> Running tests with profile: ${TEST_PROFILE}' ; \
    mvn test -q -P ${TEST_PROFILE} ; \
    \
    echo '>>> Running surefire-report:report' ; \
    mvn -DskipTests=true surefire-report:report ; \
   } > /app/logs/run.log 2>&1"