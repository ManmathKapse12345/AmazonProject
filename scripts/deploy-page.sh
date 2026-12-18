#!/usr/bin/env bash
# Publishes web/ on AWS Amplify and prints its address. Run from the project folder in Git Bash.
# If the address is new, deploy the API again with it in PageOrigins.
set -euo pipefail
# MSYS_NO_PATHCONV: Git Bash would turn the "/" in the rule below into a Windows folder.
amplify() { MSYS_NO_PATHCONV=1 aws amplify "$@" --profile eksweater --region ap-southeast-2 --output text --no-cli-pager; }

app=$(amplify list-apps --query "apps[?name=='ek-sweater'].appId | [0]")
if [ "$app" = None ]; then
  app=$(amplify create-app --name ek-sweater --query app.appId)
  amplify create-branch --app-id "$app" --branch-name main --stage PRODUCTION > /dev/null
fi
amplify update-app --app-id "$app" --custom-headers "$(cat customHttp.yml)" \
  --custom-rules 'source=/<*>,status=404-200,target=/404.html' > /dev/null

zip=$(mktemp -d)/page.zip
(cd web && python -m zipfile -c "$zip" *)
upload=$(amplify create-deployment --app-id "$app" --branch-name main --query '[jobId,zipUploadUrl]')
read -r job url <<< "$upload"
curl -fsS --upload-file "$zip" "$url"
amplify start-deployment --app-id "$app" --branch-name main --job-id "$job" > /dev/null

status=PENDING
while [[ $status =~ ^(CREATED|PENDING|PROVISIONING|RUNNING)$ ]]; do
  sleep 2
  status=$(amplify get-job --app-id "$app" --branch-name main --job-id "$job" --query job.summary.status)
done
echo "$status https://main.$app.amplifyapp.com"
[ "$status" = SUCCEED ]
