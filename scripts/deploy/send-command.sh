#!/usr/bin/env bash
set -Eeuo pipefail

image=${DEPLOY_IMAGE:?Image digest URI required}
region=${AWS_REGION:?AWS region required}
revision=${GITHUB_SHA:?Commit revision required}
instance=${EC2_INSTANCE_ID:?EC2 instance ID required}

[[ "$region" =~ ^[a-z]{2}-[a-z]+-[0-9]+$ ]]
[[ "$revision" =~ ^[0-9a-f]{40}$ ]]
[[ "$instance" =~ ^i-[0-9a-f]+$ ]]
[[ "$image" =~ ^[0-9]{12}\.dkr\.ecr\.${region}\.amazonaws\.com/[a-z0-9][a-z0-9/_-]*@sha256:[0-9a-f]{64}$ ]]

directory=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
encoded=$(base64 < "$directory/remote.sh" | tr -d '\n')
remote_command=$(cat <<EOF
set -eu
script=\$(mktemp)
trap 'rm -f -- "\$script"' EXIT
printf '%s' '$encoded' | base64 --decode > "\$script"
bash "\$script" '$image' '$region' '$revision'
EOF
)
parameters=$(jq -cn --arg command "$remote_command" \
  '{commands: [$command], executionTimeout: ["900"]}')
command_id=$(aws ssm send-command --region "$region" --instance-ids "$instance" \
  --document-name AWS-RunShellScript --timeout-seconds 60 \
  --comment "moimzip deploy $revision" --parameters "$parameters" \
  --query Command.CommandId --output text --no-cli-pager)
[[ -n "$command_id" && "$command_id" != None ]]
echo "SSM command: $command_id"

temporary=$(mktemp -d)
trap 'rm -f -- "$temporary/result.json" "$temporary/error.txt"; rmdir -- "$temporary"' EXIT
deadline=$((SECONDS + 1000))
while ((SECONDS < deadline)); do
  if ! aws ssm get-command-invocation --region "$region" --command-id "$command_id" \
    --instance-id "$instance" --output json --no-cli-pager \
    > "$temporary/result.json" 2> "$temporary/error.txt"; then
    if grep -Fq InvocationDoesNotExist "$temporary/error.txt"; then
      sleep 5
      continue
    fi
    cat "$temporary/error.txt" >&2
    exit 1
  fi
  status=$(jq -er '.Status' "$temporary/result.json")
  case "$status" in
    Success)
      jq -r '.StandardOutputContent // ""' "$temporary/result.json"
      exit 0
      ;;
    Pending|InProgress|Delayed|Cancelling)
      sleep 5
      ;;
    *)
      jq -r '.StandardOutputContent // ""' "$temporary/result.json"
      jq -r '.StandardErrorContent // ""' "$temporary/result.json" >&2
      echo "SSM deployment failed: $status" >&2
      exit 1
      ;;
  esac
done
echo "SSM result polling timed out; inspect command $command_id before retrying" >&2
exit 1
