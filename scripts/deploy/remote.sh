#!/usr/bin/env bash
set -Eeuo pipefail

image=${1:?Image digest URI required}
region=${2:?AWS region required}
revision=${3:?Commit revision required}
directory=${DEPLOY_DIRECTORY:-/home/ubuntu/moimzip-dev}
container=moimzip-dev
previous=moimzip-dev-previous
rollback_required=false
docker_config=
old_restart=

[[ "$region" =~ ^[a-z]{2}-[a-z]+-[0-9]+$ ]]
[[ "$revision" =~ ^[0-9a-f]{40}$ ]]
[[ "$image" =~ ^[0-9]{12}\.dkr\.ecr\.${region}\.amazonaws\.com/[a-z0-9][a-z0-9/_-]*@sha256:[0-9a-f]{64}$ ]]

healthy() {
  local name=$1
  local attempt
  for ((attempt = 1; attempt <= 30; attempt++)); do
    if [[ "$(docker inspect --format '{{.State.Running}}' "$name")" == true ]] \
      && curl --silent --fail --output /dev/null --connect-timeout 1 --max-time 3 \
        http://127.0.0.1:8080/v3/api-docs; then
      return 0
    fi
    sleep 3
  done
  return 1
}

finish() {
  local status=$?
  trap - EXIT INT TERM
  set +e
  if [[ "$rollback_required" == true && "$status" != 0 ]]; then
    echo 'Deployment failed; restoring previous container.'
    if docker inspect "$previous" >/dev/null 2>&1; then
      if docker inspect "$container" >/dev/null 2>&1; then
        if [[ "$(docker inspect --format '{{index .Config.Labels "com.moimzip.deploy.revision"}}' "$container")" != "$revision" ]]; then
          echo 'Container ownership changed; automatic restoration stopped.' >&2
          status=1
          rollback_required=false
        else
          if ! docker rm --force "$container" >/dev/null; then
            echo 'Could not remove failed container; manual restoration required.' >&2
            rollback_required=false
          fi
        fi
      fi
      if [[ "$rollback_required" == true ]]; then
        if ! docker rename "$previous" "$container"; then
          echo 'Could not restore container name; manual restoration required.' >&2
          rollback_required=false
        fi
      fi
    fi
    if [[ "$rollback_required" == true ]]; then
      if docker update --restart="$old_restart" "$container" >/dev/null \
        && docker start "$container" >/dev/null && healthy "$container"; then
        echo 'Previous container restored; deployment remains failed.'
      else
        echo 'Previous container did not recover; manual intervention required.' >&2
      fi
    fi
  fi
  if [[ -n "$docker_config" ]]; then
    rm -f -- "$docker_config/config.json"
    rmdir -- "$docker_config"
  fi
  exit "$status"
}

trap finish EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

test -f "$directory/app.env"
test -f "$directory/rds-truststore.p12"
exec 9>"$directory/deploy.lock"
flock -n 9 || { echo 'Another deployment is running.' >&2; exit 1; }

docker inspect "$container" >/dev/null
old_restart=$(docker inspect --format '{{.HostConfig.RestartPolicy.Name}}' "$container")
docker_config=$(mktemp -d)
export DOCKER_CONFIG="$docker_config"
registry=${image%%/*}
aws_cli=${AWS_CLI:-/usr/local/bin/aws}
if [[ ! -x "$aws_cli" ]]; then
  aws_cli=$(command -v aws)
fi
"$aws_cli" ecr get-login-password --region "$region" --cli-connect-timeout 10 --cli-read-timeout 30 \
  | docker login --username AWS --password-stdin "$registry"
timeout 300 docker pull "$image"
[[ "$(docker image inspect --format '{{.Architecture}}' "$image")" == arm64 ]]

if docker inspect "$previous" >/dev/null 2>&1; then
  [[ "$(docker inspect --format '{{.State.Running}}' "$previous")" == false ]]
  docker rm "$previous" >/dev/null
fi

rollback_required=true
docker update --restart=no "$container" >/dev/null
docker stop --time 60 "$container" >/dev/null
docker rename "$container" "$previous"
docker run --detach --name "$container" --restart unless-stopped --stop-timeout 60 \
  --memory 512m --memory-swap 1g \
  --env-file "$directory/app.env" \
  --mount "type=bind,src=$directory/rds-truststore.p12,dst=/run/certs/rds-truststore.p12,readonly" \
  --env 'JAVA_TOOL_OPTIONS=-Xms64m -Xmx192m -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=64m -Xss512k' \
  --label "com.moimzip.deploy.revision=$revision" \
  --publish 127.0.0.1:8080:8080 "$image" >/dev/null
healthy "$container"
rollback_required=false
echo "Deployment healthy: $revision"
