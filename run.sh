#!/usr/bin/env bash
# One command to build, test, start and try the application (Linux / macOS / Git Bash).
#
#   ./run.sh               run the tests, start the app in the background, run the demo
#   ./run.sh --skip-tests  same, without running the tests
#   ./run.sh stop          stop the app
#   PORT=9090 ./run.sh     use another port (default 8080)
set -euo pipefail
cd "$(dirname "$0")"

PORT="${PORT:-8080}"
BASE_URL="http://localhost:$PORT"
JAR="target/RestaurantApp-0.0.1-SNAPSHOT.jar"
# each port gets its own copy of the jar, log and pid file, so a rebuild or a second instance
# never touches a running instance's files
RUN_JAR="target/run/RestaurantApp-$PORT.jar"
PID_FILE="target/run/app-$PORT.pid"
LOG_FILE="target/app-$PORT.log"

port_in_use() { curl -s -o /dev/null "$BASE_URL/" ; }
is_our_app() { curl -s "$BASE_URL/api/restaurants/1/menus/monday" 2>/dev/null | grep -q "Arancini"; }
is_windows() { case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) return 0 ;; *) return 1 ;; esac; }

stop_app() {
  if ! is_our_app; then
    echo "RestaurantApp is not running on port $PORT."
    rm -f "$PID_FILE"
    return
  fi
  if is_windows; then
    # on Windows the PID of "java" may belong to a launcher, so stop the process that owns the port
    local pid
    pid="$(netstat -ano | awk -v p=":$PORT" '$2 ~ p"$" && $4 == "LISTENING" { print $5; exit }')"
    taskkill //F //PID "$pid" > /dev/null
  else
    kill "$(cat "$PID_FILE")"
  fi
  rm -f "$PID_FILE"
  echo "Stopped RestaurantApp on port $PORT."
}

java_major() { "$1" -version 2>&1 | head -1 | sed -E 's/.*version "([0-9]+).*/\1/'; }

# Java 21+ is required (virtual threads). Use JAVA_HOME if it is new enough, else java on the PATH.
find_java() {
  if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" && "$(java_major "$JAVA_HOME/bin/java")" -ge 21 ]]; then
    JAVA="$JAVA_HOME/bin/java"
    return
  fi
  if command -v java > /dev/null && [[ "$(java_major java)" -ge 21 ]]; then
    JAVA="$(command -v java)"
    # make the Maven Wrapper use the same JDK
    JAVA_HOME="$(cd "$(dirname "$JAVA")/.." && pwd)"
    export JAVA_HOME
    return
  fi
  echo "Java 21+ is required (set JAVA_HOME to a JDK 21, or put it first on the PATH)."
  exit 1
}

case "${1:-}" in
  stop|--stop) stop_app; exit 0 ;;
  ""|--skip-tests) ;;
  *) echo "Usage: ./run.sh [--skip-tests | stop]"; exit 1 ;;
esac

command -v curl > /dev/null || { echo "curl is required."; exit 1; }
find_java

if port_in_use; then
  if is_our_app; then
    echo "RestaurantApp is already running on port $PORT. Stop it first: ./run.sh stop"
  else
    echo "Port $PORT is used by another program. Use another port: PORT=9090 ./run.sh"
  fi
  exit 1
fi

print_test_summary() {
  local total=0 line name tests
  for report in target/surefire-reports/TEST-*.xml; do
    line="$(grep -o '<testsuite [^>]*' "$report")"
    name="$(echo "$line" | grep -o ' name="[^"]*"' | sed 's/ name="//; s/"$//; s/.*\.//')"
    tests="$(echo "$line" | grep -o ' tests="[0-9]*"' | grep -o '[0-9]\+')"
    total=$((total + tests))
    printf "  %-38s %3s tests\n" "$name" "$tests"
  done
  echo "All $total tests passed."
}

if [[ "${1:-}" == "--skip-tests" ]]; then
  echo "== Building (tests skipped) =="
  sh ./mvnw -q package -DskipTests
else
  echo "== Building and running the unit and integration tests =="
  rm -rf target/surefire-reports
  if ! sh ./mvnw -q package; then
    echo "Build or tests failed: see the output above and target/surefire-reports."
    exit 1
  fi
  print_test_summary
fi

echo
echo "== Starting the application on port $PORT =="
mkdir -p target/run
cp "$JAR" "$RUN_JAR"
# DEBUG for the event package prints each outbox event as the relay publishes it (Kafka is off locally)
nohup "$JAVA" -jar "$RUN_JAR" --server.port="$PORT" \
      --logging.level.com.example.restaurantapp.event=DEBUG > "$LOG_FILE" 2>&1 &
echo $! > "$PID_FILE"
for _ in $(seq 1 60); do
  is_our_app && break
  if ! kill -0 "$(cat "$PID_FILE")" 2> /dev/null; then
    echo "The application failed to start. Last lines of $LOG_FILE:"
    tail -n 30 "$LOG_FILE"
    exit 1
  fi
  sleep 1
done
is_our_app || { echo "The application did not start within 60 s. See $LOG_FILE"; exit 1; }
echo "Started."

echo
bash ./demo.sh "$BASE_URL" || true
sleep 1 # let the outbox relay publish the last events

echo
echo "== From the application log: orders and the events relayed for them =="
grep -E "Order [0-9]+ (created|status)|Idempotent replay|Concurrent update|Kafka disabled, event" "$LOG_FILE" \
  | sed -E 's/.*\] [^ ]+ +: //; s/Kafka disabled, event/event/' | tail -n 12

echo
echo "The application keeps running:"
echo "  Menu     $BASE_URL/api/restaurants/1/menus/monday"
echo "  Swagger  $BASE_URL/swagger-ui.html"
echo "  Logs     $LOG_FILE"
if [[ "$PORT" == "8080" ]]; then echo "  Stop     ./run.sh stop"; else echo "  Stop     PORT=$PORT ./run.sh stop"; fi
