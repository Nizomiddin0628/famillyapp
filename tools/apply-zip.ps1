<#
Applies a project zip from Claude to this repository, then commits and pushes it to GitHub.

Each zip holds the whole project, so afterwards the folder matches the zip exactly and files
missing from the zip are deleted. Local-only things are never touched: .git, .venv, .env,
db.sqlite3, task photos (media), build output, IDE folders, the app's google-services.json.

Run it from the repository folder:
    powershell -ExecutionPolicy Bypass -File tools\apply-zip.ps1 "$HOME\Downloads\famillyapp-0.1.2.zip"
#>
param(
    [Parameter(Mandatory = $true, Position = 0)]
    [string]$Zip,
    [string]$Repo = ""
)

function Stop-Here([string]$Message) {
    Write-Host ""
    Write-Host "STOP: $Message" -ForegroundColor Red
    exit 1
}

function Assert-Ok([string]$Step) {
    if ($LASTEXITCODE -ne 0) { Stop-Here "$Step failed (see the lines above). Nothing was sent to GitHub." }
}

# --- Checks before anything is changed ------------------------------------------------
if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    Stop-Here "Git is not installed. Install it from https://git-scm.com/download/win, then open a new PowerShell window."
}
if (-not $Repo) { $Repo = (Get-Location).Path }
if (-not (Test-Path -LiteralPath (Join-Path $Repo ".git"))) {
    Stop-Here "Not a git repository: $Repo. Go to the famillyapp folder first (cd)."
}
if (-not (Test-Path -LiteralPath $Zip -PathType Leaf)) { Stop-Here "Zip file not found: $Zip" }
$Zip = (Resolve-Path -LiteralPath $Zip).Path
$Repo = (Resolve-Path -LiteralPath $Repo).Path
Set-Location -LiteralPath $Repo

$email = git config user.email
if (-not $email) {
    Stop-Here 'Git does not know who you are yet. Run these two lines, then this command again:
  git config --global user.name "Your Name"
  git config --global user.email "the-email-of-your-github-account"'
}

# --- 1. This laptop must hold exactly what GitHub has (you work on two laptops) --------
Write-Host "1/4 Checking this folder against GitHub..."
$local = @(git status --porcelain)
Assert-Ok "git status"
if ($local.Count -gt 0) {
    $local | ForEach-Object { Write-Host "  $_" }
    Stop-Here "This folder has changes that are not on GitHub (listed above). Send this output to Claude. Nothing was changed."
}
git fetch -q origin
Assert-Ok "git fetch"
$remoteMain = git ls-remote --heads origin main
Assert-Ok "git ls-remote"
if ($remoteMain) {
    git checkout -q main
    Assert-Ok "git checkout main"
    git pull -q --ff-only origin main
    Assert-Ok "git pull"
} else {
    # The GitHub repository is still empty: make sure the first commit lands on main.
    git symbolic-ref HEAD refs/heads/main
    Assert-Ok "git symbolic-ref"
}

# --- 2. Unpack the zip -------------------------------------------------------------------
Write-Host "2/4 Unpacking $(Split-Path -Leaf $Zip)..."
$work = Join-Path ([IO.Path]::GetTempPath()) ("famillyapp-" + [guid]::NewGuid().ToString("N"))
try {
    Expand-Archive -LiteralPath $Zip -DestinationPath $work -ErrorAction Stop
} catch {
    Stop-Here "Could not unpack the zip: $($_.Exception.Message)"
}
$top = @(Get-ChildItem -LiteralPath $work -Force)
if ($top.Count -eq 1 -and $top[0].PSIsContainer) { $src = $top[0].FullName } else { $src = $work }
if (-not (Test-Path -LiteralPath (Join-Path $src "backend\manage.py"))) {
    Remove-Item -LiteralPath $work -Recurse -Force
    Stop-Here "This zip does not look like the project (backend\manage.py is missing). Nothing was changed."
}

# The commit message travels in the zip but is not part of the project.
$msgFile = "$work.commit-message.txt"
$zipMsg = Join-Path $src "COMMIT_MSG.txt"
if (Test-Path -LiteralPath $zipMsg) {
    Move-Item -LiteralPath $zipMsg -Destination $msgFile
} else {
    Set-Content -LiteralPath $msgFile -Value "Update from $(Split-Path -Leaf $Zip)" -Encoding ASCII
}

# --- 3. Make the folder match the zip ----------------------------------------------------
Write-Host "3/4 Copying the files into $Repo..."
$keepDirs = @(".git", ".venv", "venv", "__pycache__", ".idea", ".vscode", ".gradle", "build", ".kotlin", "staticfiles", "media", "node_modules")
$keepFiles = @(".env", "db.sqlite3", "db.sqlite3-wal", "db.sqlite3-shm", "local.properties", "google-services.json")
# /MIR deletes what the zip no longer has; names in /XD and /XF are neither copied nor deleted.
# /IS /IT copy every file even when size and time look the same, so no change can be skipped.
robocopy $src $Repo /MIR /IS /IT /XD $keepDirs /XF $keepFiles /R:1 /W:1 /NFL /NDL /NJH /NJS /NP | Out-Null
$copyCode = $LASTEXITCODE
Remove-Item -LiteralPath $work -Recurse -Force
if ($copyCode -ge 8) {
    Remove-Item -LiteralPath $msgFile -Force
    Stop-Here "Copying failed (robocopy code $copyCode). Run 'git status' and send the output to Claude."
}

# --- 4. Commit and push together -------------------------------------------------------
Write-Host "4/4 Sending to GitHub..."
git -c core.safecrlf=false add -A
Assert-Ok "git add"
$changed = @(git diff --cached --name-status)
if ($changed.Count -eq 0) {
    Remove-Item -LiteralPath $msgFile -Force
    Write-Host ""
    Write-Host "No changes: GitHub already has this version." -ForegroundColor Green
    exit 0
}
$changed | ForEach-Object { Write-Host "  $_" }
git commit -q -F $msgFile
Assert-Ok "git commit"
Remove-Item -LiteralPath $msgFile -Force
git push -q -u origin main
if ($LASTEXITCODE -ne 0) {
    Stop-Here "The commit is saved on this laptop but did not reach GitHub. Fix the problem above, then run: git push -u origin main"
}

Write-Host ""
Write-Host ("Done: " + (git log -1 --format="%h %s")) -ForegroundColor Green
Write-Host "GitHub has the new version. Next: update the server."
