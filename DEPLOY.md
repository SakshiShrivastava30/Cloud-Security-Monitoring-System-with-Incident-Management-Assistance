# Put CloudMonitor online with AWS

You end up with one web address that the whole team opens and signs in to. One small AWS server in Mumbai runs the dashboard, the backend and the database. The monitoring agent stays on the laptops it watches.

## What it costs

A new AWS account on the **Free plan** gets $100 in credits, and AWS says you can't be charged on that plan. This server uses about **$22 of credits a month** if it's always on, so $100 lasts about 4.5 months. You can earn up to $100 more by trying some AWS services.

The Free plan ends after 6 months, or when the credits run out, whichever is first. AWS then closes the account, and you lose access to the site and its data unless you move to a paid plan within 90 days.

## 1. Put the code on GitHub (branch `deploy-aws`)

Save `aws-deploy.zip` in Downloads. In PowerShell, from the repository folder:

```powershell
git status --short
```

If it lists files, commit them on their own branch first. Then:

```powershell
git switch main
git pull
git switch -c deploy-aws
Expand-Archive "$HOME\Downloads\aws-deploy.zip" -DestinationPath . -Force
git add .
git commit -m "Add AWS deployment and demo fixes"
git push -u origin deploy-aws
```

`main` doesn't change. The zip also contains the earlier demo fixes, which matter more on a public site.

## 2. Create the AWS account

1. Sign up at https://aws.amazon.com/free/ and choose the **Free** plan, not Paid. Sign-up usually asks for a payment card.
2. Turn on two-step sign-in (MFA) for the account under **Security credentials**.

## 3. Create the server

1. Open https://ap-south-1.console.aws.amazon.com/cloudformation/home?region=ap-south-1#/stacks/create
2. Choose **Upload a template file** and pick `deploy/aws-cloudformation.yaml` from the repository folder. Click **Next**.
3. Stack name: `cloudmonitor`. Enter your **AdminEmail** and an **AdminPassword** of 12 or more characters. Leave the rest. Click **Next**.
4. Tick the box that says AWS may create IAM resources. Click **Next**, then **Submit**.
5. When the status is **CREATE_COMPLETE**, open the **Outputs** tab. **Website** is your address.
6. Wait about 15 minutes for the server to build the app, then open the address.

## 4. Let the team in

1. On the sign-in page, choose **Admin** and sign in with the email and password from step 3.
2. Change the password in **Settings & Configuration**.
3. In **User & Team Management**, add each teammate with a role and a first password.
4. Send them the address. On the sign-in page they must choose the role you gave them.

"Create account" is turned off on the public site, because anyone could open it. The site starts with an empty database, separate from the one on your laptop.

## 5. Send laptop activity to the site

Do this after your presentation. Each laptop sends its events to **one** place: your local backend or the site.

1. Get the agent key. In the AWS console, open **EC2 > Instances**, select `cloudmonitor`, then **Connect > Session Manager > Connect**, and run:
   ```bash
   sudo grep MONITOR_AGENT_API_KEY /opt/cloudmonitor/deploy/.env
   ```
2. On the laptop, start the monitor as usual. In the sync window (use your own address):
   ```powershell
   $env:MONITOR_API_URL = "https://YOUR-ADDRESS.sslip.io/api/monitor/events/batch"
   $env:MONITOR_AGENT_API_KEY = Read-Host "Agent key"
   cd Backend\monitor-agent
   python .\sync_events.py --watch
   ```

Everyone who can sign in sees that laptop's activity: programs, files, network connections and sign-ins. Ask teammates before you add theirs. To go back to local, close that window and start sync the old way.

## Looking after it

| To do this | Do this |
|---|---|
| Put new code online | Push to `deploy-aws`, then in Session Manager run `sudo /opt/cloudmonitor/deploy/update.sh` |
| Save credits | **EC2 > Instance state > Stop**, and **Start** when needed. The address and data stay. Stopped, it uses about $5.50 a month. |
| See why it isn't working | `sudo tail -50 /var/log/cloud-init-output.log` for the first build, or `sudo docker logs --tail 50 cloudmonitor-app-1` |
| Back up the data | `sudo docker exec cloudmonitor-db-1 pg_dump -U postgres -Fc cloud_security_monitoring > ~/backup.dump` |
| Remove everything | Delete the `cloudmonitor` stack in CloudFormation. **This deletes the data too.** |

Don't use **Update stack** in CloudFormation. It can replace the server and erase the data.

The honeypot addresses are public on purpose, so expect real alerts from internet scanners.
