#!/usr/bin/env bash
set -euo pipefail

command=${0##*/}
state=${FAKE_STATE:?}
mode=$(cat "$state/mode")
containers="$state/containers"
{
  printf '%s' "$command"
  printf ' <%s>' "$@"
  printf '\n'
} >> "$state/calls"

case "$command" in
  sleep) exit 0 ;;
  timeout) shift; exec "$@" ;;
  aws)
    if [[ "$1" == ecr ]]; then
      echo test-token
    elif [[ "$2" == send-command ]]; then
      [[ "$mode" != send-fail ]] || exit 1
      while (($#)); do
        if [[ "$1" == --parameters ]]; then
          printf '%s' "$2" > "$state/parameters.json"
          break
        fi
        shift
      done
      echo test-id
    else
      count=$(cat "$state/polls")
      echo "$((count + 1))" > "$state/polls"
      if [[ "$mode" == query-fail ]]; then
        echo AccessDenied >&2
        exit 1
      elif [[ "$mode" == eventual-success && "$count" == 0 ]]; then
        echo InvocationDoesNotExist >&2
        exit 1
      elif [[ "$mode" == eventual-success && "$count" == 1 ]]; then
        echo '{"Status":"InProgress"}'
      elif [[ "$mode" == remote-fail ]]; then
        echo '{"Status":"Failed","StandardErrorContent":"remote error"}'
      else
        echo '{"Status":"Success","StandardOutputContent":"remote healthy"}'
      fi
    fi
    ;;
  curl)
    current="$containers/moimzip-dev"
    [[ -d "$current" && "$(cat "$current/running")" == true ]] || exit 1
    if [[ "$(cat "$current/kind")" == new ]]; then
      case "$mode" in
        owner-changed) echo other-deployment > "$current/revision"; exit 1 ;;
        health-fail|remove-fail|restore-name-fail|restore-start-fail) exit 1 ;;
      esac
    fi
    ;;
  docker)
    action=$1
    shift
    case "$action" in
      login) cat > /dev/null ;;
      pull) [[ "$mode" != pull-fail ]] ;;
      image) echo arm64 ;;
      inspect)
        name=${!#}
        item="$containers/$name"
        [[ -d "$item" ]] || exit 1
        if [[ "${1:-}" == --format ]]; then
          case "$2" in
            *State.Running*) cat "$item/running" ;;
            *RestartPolicy*) cat "$item/restart" ;;
            *Labels*) cat "$item/revision" ;;
          esac
        else
          echo '{}'
        fi
        ;;
      update) echo "${1#*=}" > "$containers/${!#}/restart" ;;
      stop) echo false > "$containers/${!#}/running" ;;
      rename)
        [[ "$1" != moimzip-dev-previous || "$mode" != restore-name-fail ]] || exit 1
        mv -- "$containers/$1" "$containers/$2"
        ;;
      rm)
        name=${!#}
        [[ "$name" != moimzip-dev || "$mode" != remove-fail ]] || exit 1
        rm -f -- "$containers/$name/"{kind,running,restart,revision}
        rmdir -- "$containers/$name"
        ;;
      start)
        [[ "$mode" != restore-start-fail ]] || exit 1
        echo true > "$containers/${!#}/running"
        ;;
      run)
        printf '%s\n' "$@" > "$state/run-args"
        while (($#)); do
          if [[ "$1" == --label ]]; then
            revision=${2#*=}
            break
          fi
          shift
        done
        item="$containers/moimzip-dev"
        mkdir "$item"
        echo new > "$item/kind"
        echo true > "$item/running"
        echo unless-stopped > "$item/restart"
        echo "$revision" > "$item/revision"
        [[ "$mode" != run-fail ]]
        ;;
      *) echo "Unexpected docker command: $action" >&2; exit 1 ;;
    esac
    ;;
  *) echo "Unexpected command: $command" >&2; exit 1 ;;
esac
