#!/usr/bin/env bash
set -Eeuo pipefail

directory=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
workspace=$(mktemp -d)
trap 'rm -rf -- "$workspace"' EXIT
export FAKE_STATE="$workspace/state"
bin="$workspace/bin"
mkdir "$bin"
cp "$directory/mock-command.sh" "$bin/mock-command"
chmod 755 "$bin/mock-command"
for command in aws docker curl sleep timeout; do
  ln -s "$bin/mock-command" "$bin/$command"
done
export PATH="$bin:$PATH"
export AWS_CLI="$bin/aws"
export DEPLOY_IMAGE
DEPLOY_IMAGE="825514933121.dkr.ecr.ap-northeast-2.amazonaws.com/moimzip-be@sha256:$(printf 'b%.0s' {1..64})"
export AWS_REGION=ap-northeast-2
export GITHUB_SHA
GITHUB_SHA=$(printf 'a%.0s' {1..40})
export EC2_INSTANCE_ID=i-0cdfb2d29ed24c6a3
result=0
count=0

make_container() {
  local name=$1 kind=$2 running=$3 restart=$4
  mkdir -p "$FAKE_STATE/containers/$name"
  printf '%s\n' "$kind" > "$FAKE_STATE/containers/$name/kind"
  printf '%s\n' "$running" > "$FAKE_STATE/containers/$name/running"
  printf '%s\n' "$restart" > "$FAKE_STATE/containers/$name/restart"
  touch "$FAKE_STATE/containers/$name/revision"
}

reset() {
  rm -rf -- "$FAKE_STATE"
  mkdir -p "$FAKE_STATE/containers"
  echo "${1:-success}" > "$FAKE_STATE/mode"
  echo 0 > "$FAKE_STATE/polls"
  touch "$FAKE_STATE/calls" "$FAKE_STATE/app.env" "$FAKE_STATE/rds-truststore.p12"
  export DEPLOY_DIRECTORY="$FAKE_STATE"
  make_container moimzip-dev old true unless-stopped
}

run_remote() {
  result=0
  bash "$directory/../remote.sh" "$DEPLOY_IMAGE" "$AWS_REGION" "$GITHUB_SHA" \
    > "$workspace/output" 2> "$workspace/error" || result=$?
}

run_sender() {
  result=0
  bash "$directory/../send-command.sh" > "$workspace/output" 2> "$workspace/error" || result=$?
}

assert_old_running() {
  [[ "$(cat "$FAKE_STATE/containers/moimzip-dev/kind")" == old ]]
  [[ "$(cat "$FAKE_STATE/containers/moimzip-dev/running")" == true ]]
  [[ "$(cat "$FAKE_STATE/containers/moimzip-dev/restart")" == unless-stopped ]]
}

passed() {
  count=$((count + 1))
  echo "PASS: $1"
}

assert_absent() {
  if grep -Fq -- "$1" "$2"; then
    echo "Unexpected output: $1" >&2
    exit 1
  fi
}

reset
make_container moimzip-dev-previous older false no
run_remote
[[ "$result" == 0 ]]
[[ "$(cat "$FAKE_STATE/containers/moimzip-dev/kind")" == new ]]
[[ "$(cat "$FAKE_STATE/containers/moimzip-dev-previous/kind")" == old ]]
[[ "$(cat "$FAKE_STATE/containers/moimzip-dev-previous/running")" == false ]]
[[ "$(cat "$FAKE_STATE/containers/moimzip-dev-previous/restart")" == no ]]
grep -Fxq 512m "$FAKE_STATE/run-args"
grep -Fxq 1g "$FAKE_STATE/run-args"
grep -Fxq "$FAKE_STATE/app.env" "$FAKE_STATE/run-args"
grep -Fxq 127.0.0.1:8080:8080 "$FAKE_STATE/run-args"
grep -Fq readonly "$FAKE_STATE/run-args"
pull_line=$(grep -n '^docker <pull>' "$FAKE_STATE/calls" | cut -d: -f1)
stop_line=$(grep -n '^docker <stop>' "$FAKE_STATE/calls" | cut -d: -f1)
((pull_line < stop_line))
passed 'success, runtime options, one backup, pull before stop'

reset pull-fail
run_remote
[[ "$result" != 0 ]]
assert_old_running
assert_absent 'docker <stop>' "$FAKE_STATE/calls"
passed 'download failure leaves current server running'

for mode in run-fail health-fail; do
  reset "$mode"
  run_remote
  [[ "$result" != 0 ]]
  assert_old_running
  grep -Fq 'Previous container restored' "$workspace/output"
  passed "$mode restores previous server and reports failure"
done

reset
make_container moimzip-dev-previous older true unless-stopped
run_remote
[[ "$result" != 0 ]]
assert_old_running
[[ "$(cat "$FAKE_STATE/containers/moimzip-dev-previous/running")" == true ]]
passed 'running backup is not removed'

reset owner-changed
run_remote
[[ "$result" != 0 ]]
[[ "$(cat "$FAKE_STATE/containers/moimzip-dev/revision")" == other-deployment ]]
[[ "$(cat "$FAKE_STATE/containers/moimzip-dev-previous/kind")" == old ]]
grep -Fq 'Container ownership changed' "$workspace/error"
passed 'another deployment container is not removed'

reset
exec 9>"$FAKE_STATE/deploy.lock"
flock -n 9
run_remote
exec 9>&-
[[ "$result" != 0 ]]
[[ ! -s "$FAKE_STATE/calls" ]]
grep -Fq 'Another deployment is running' "$workspace/error"
passed 'concurrent deployment is blocked'

for mode in remove-fail restore-name-fail restore-start-fail; do
  reset "$mode"
  run_remote
  [[ "$result" != 0 ]]
  assert_absent 'Previous container restored' "$workspace/output"
  grep -Fq manual "$workspace/error"
  grep -Fxq old "$FAKE_STATE/containers/"*/kind
  passed "$mode requires manual restoration"
done

reset
DEPLOY_IMAGE="$DEPLOY_IMAGE; touch /tmp/injected" run_sender
[[ "$result" != 0 ]]
[[ ! -s "$FAKE_STATE/calls" ]]
passed 'invalid image is rejected before sending a command'

reset eventual-success
run_sender
[[ "$result" == 0 ]]
[[ "$(cat "$FAKE_STATE/polls")" == 3 ]]
grep -Fq 'remote healthy' "$workspace/output"
jq -e '.executionTimeout == ["900"] and (.commands | length == 1)' "$FAKE_STATE/parameters.json" > /dev/null
grep -Fq 'base64 --decode' "$FAKE_STATE/parameters.json"
passed 'SSM JSON, explicit timeout, eventual consistency and success'

for mode in remote-fail query-fail send-fail; do
  reset "$mode"
  run_sender
  [[ "$result" != 0 ]]
  assert_absent 'remote healthy' "$workspace/output"
  passed "$mode is not reported as deployment success"
done

echo "$count deployment checks passed."
