<#
What a parent does in the parent app, done from PowerShell until that app exists:
sign in, make the family and the child, connect the child's phone, set the daily limit,
lock the phone, block apps.

    powershell -ExecutionPolicy Bypass -File tools\parent.ps1 help

The sign-in is kept in %USERPROFILE%\.famillyapp\parent.json (outside the repository, so it is
never committed). Nothing here is sent anywhere except to the family app server.
This file is plain ASCII on purpose: Windows PowerShell 5.1 reads scripts without a BOM as ANSI.
#>
param(
    [Parameter(Position = 0)][string]$Command = "help",
    [Parameter(Position = 1)][string]$Value = "",
    [Parameter(Position = 2)][string]$Value2 = "",
    [Parameter(Position = 3)][string]$Value3 = ""
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Api = "https://famillyapp.185-196-215-179.sslip.io/api/v1/"
if ($env:FAMILLYAPP_API) { $Api = $env:FAMILLYAPP_API }
$StateDir = Join-Path $HOME ".famillyapp"
$StateFile = Join-Path $StateDir "parent.json"
$Self = "powershell -ExecutionPolicy Bypass -File tools\parent.ps1"

function Stop-Here([string]$Message) {
    Write-Host ""
    Write-Host "STOP: $Message" -ForegroundColor Red
    exit 1
}

# --- The saved sign-in ---------------------------------------------------------------------

function Read-State {
    $state = @{ access = ""; refresh = ""; family = ""; child = ""; review = @(); rewards = @() }
    if (Test-Path -LiteralPath $StateFile) {
        $saved = Get-Content -LiteralPath $StateFile -Raw | ConvertFrom-Json
        foreach ($key in @("access", "refresh", "family", "child")) {
            if ($saved.$key) { $state[$key] = [string]$saved.$key }
        }
        # The numbers shown by "review" and "rewards", so "ok 1" or "give 2" mean what was on the screen.
        foreach ($key in @("review", "rewards")) {
            if ($saved.$key) { $state[$key] = @($saved.$key | ForEach-Object { [string]$_ }) }
        }
    }
    return $state
}

# 2026-12-01T12:00:00Z (as the server sends it) in this computer's time: 01.12 17:00.
function Format-Time($Value) {
    if (-not $Value) { return "-" }
    try {
        if ($Value -is [DateTime]) { return $Value.ToLocalTime().ToString("dd.MM HH:mm") }
        return ([DateTimeOffset]::Parse([string]$Value)).ToLocalTime().ToString("dd.MM HH:mm")
    } catch {
        return [string]$Value
    }
}

function Format-Minutes([int]$Seconds) {
    $minutes = [int][Math]::Floor($Seconds / 60)
    if ($minutes -ge 60) { return "{0} soat {1} daq" -f [int][Math]::Floor($minutes / 60), ($minutes % 60) }
    return "{0} daq" -f $minutes
}

# The id behind a number of the last "review" or "rewards" list.
function Pick-Saved([string]$Key, [string]$Number, [string]$ListCommand) {
    $state = Read-State
    $list = @($state[$Key])
    $n = 0
    if (-not [int]::TryParse($Number, [ref]$n) -or $n -lt 1 -or $n -gt $list.Count) {
        Stop-Here "Raqamni ro'yxatdan oling: $Self $ListCommand"
    }
    return $list[$n - 1]
}

function Save-State($State) {
    if (-not (Test-Path -LiteralPath $StateDir)) { New-Item -ItemType Directory -Path $StateDir | Out-Null }
    $State | ConvertTo-Json | Set-Content -LiteralPath $StateFile -Encoding UTF8
}

# --- Talking to the server -------------------------------------------------------------------

# Returns @{ Status = <http status>; Data = <parsed JSON or $null> }. Never throws for an HTTP error.
function Send-Raw([string]$Method, [string]$Path, $Body, [string]$Token) {
    $headers = @{}
    if ($Token) { $headers["Authorization"] = "Bearer $Token" }
    $request = @{ Uri = ($Api + $Path); Method = $Method; Headers = $headers; UseBasicParsing = $true; TimeoutSec = 30 }
    if ($null -ne $Body) {
        $json = ConvertTo-Json -InputObject $Body -Depth 6 -Compress
        $request["Body"] = [Text.Encoding]::UTF8.GetBytes($json)
        $request["ContentType"] = "application/json; charset=utf-8"
    }
    $status = 0
    $text = ""
    try {
        $response = Invoke-WebRequest @request
        $status = [int]$response.StatusCode
        # Read the bytes as UTF-8 ourselves: PowerShell 5.1 would take them for Latin-1.
        $text = [Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray())
    } catch {
        $failed = $_.Exception.Response
        if ($null -eq $failed) { Stop-Here ("Serverga ulanib bo'lmadi: " + $_.Exception.Message) }
        $status = [int]$failed.StatusCode
        if ($_.ErrorDetails -and $_.ErrorDetails.Message) {
            $text = [string]$_.ErrorDetails.Message
        } else {
            try {
                $reader = New-Object IO.StreamReader($failed.GetResponseStream(), [Text.Encoding]::UTF8)
                $text = $reader.ReadToEnd()
            } catch {
                $text = ""
            }
        }
    }
    $data = $null
    if ($text) {
        $trimmed = $text.TrimStart()
        if ($trimmed.StartsWith("{") -or $trimmed.StartsWith("[")) {
            try { $data = $trimmed | ConvertFrom-Json } catch { $data = $null }
        }
    }
    return @{ Status = $status; Data = $data }
}

function Stop-OnError($Reply) {
    $code = ""
    $detail = ""
    if ($null -ne $Reply.Data) {
        $code = [string]$Reply.Data.code
        $detail = [string]$Reply.Data.detail
    }
    $hint = ""
    switch ($code) {
        "plan_limit" { $hint = "Tarif chegarasi: Bepul tarifda 1 bola, 2 katta, har bolaga 1 telefon." }
        "family_exists" { $hint = "Sizda oila bor. Yangi bolani shu oilaga qo'shing: $Self child <ism>" }
        "invalid_code" { $hint = "Kod noto'g'ri." }
        "code_expired" { $hint = "Kod eskirgan. Qayta kiring: $Self login <telefon>" }
        "code_requested_too_soon" { $hint = "Bir daqiqa kutib, qayta urinib ko'ring." }
        "too_many_codes" { $hint = "Bu raqamga juda ko'p kod so'raldi. Keyinroq urinib ko'ring." }
        "country_not_supported" { $hint = "Faqat +998 raqamlar bilan kirish mumkin." }
        "pairing_expired" { $hint = "15 daqiqa o'tib ketgan. Yangi kod oling: $Self code" }
        "validation_error" { $hint = ($Reply.Data.fields | ConvertTo-Json -Depth 4 -Compress) }
        "not_enough_points" { $hint = ("Ball yetmaydi: bor {0}, kerak {1}." -f $Reply.Data.balance, $Reply.Data.needed) }
        "too_many_tasks" { $hint = "Vazifa juda ko'p. Eskilarini arxivlang." }
        "already_approved" { $hint = "Bu topshiriq allaqachon tasdiqlangan." }
        "photo_gone" { $hint = "Rasm saqlanmagan: rasmlar 7 kundan keyin o'chiriladi." }
    }
    Stop-Here ("Server rad etdi ({0} {1}): {2} {3}" -f $Reply.Status, $code, $detail, $hint)
}

# A call as the signed-in parent. Gets a new access token by itself when the old one ran out (30 minutes).
function Call([string]$Method, [string]$Path, $Body = $null) {
    $state = Read-State
    if (-not $state.access) { Stop-Here "Avval kiring: $Self login <telefon raqam>" }
    $reply = Send-Raw $Method $Path $Body $state.access
    if ($reply.Status -eq 401 -and $state.refresh) {
        $fresh = Send-Raw "POST" "auth/refresh/" @{ refresh = $state.refresh } ""
        if ($fresh.Status -ne 200) { Stop-Here "Kirish muddati tugagan. Qayta kiring: $Self login <telefon raqam>" }
        $state.access = [string]$fresh.Data.access
        Save-State $state
        $reply = Send-Raw $Method $Path $Body $state.access
    }
    if ($reply.Status -lt 200 -or $reply.Status -ge 300) { Stop-OnError $reply }
    return $reply.Data
}

# --- Which family and which child the commands work on -------------------------------------------

function Get-Family {
    $families = @(Call "GET" "families/")
    $state = Read-State
    $family = $null
    foreach ($item in $families) {
        if ($state.family -and $item.id -eq $state.family) { $family = $item }
    }
    if ($null -eq $family) {
        foreach ($item in $families) {
            if ($null -eq $family -and $item.role -eq "parent") { $family = $item }
        }
    }
    if ($null -eq $family) { Stop-Here "Oila yo'q. Yarating: $Self family <oila nomi>" }
    if ($state.family -ne $family.id) {
        $state.family = [string]$family.id
        $state.child = ""
        Save-State $state
    }
    return $family
}

function Get-Child {
    $family = Get-Family
    $children = @($family.children)
    if ($children.Count -eq 0) { Stop-Here "Bola yo'q. Qo'shing: $Self child <ism>" }
    $state = Read-State
    $child = $null
    foreach ($item in $children) {
        if ($state.child -and $item.id -eq $state.child) { $child = $item }
    }
    if ($null -eq $child) {
        $child = $children[0]
        $state.child = [string]$child.id
        Save-State $state
    }
    return $child
}

# The package of an app on the child's phone, given the package itself or a part of the app's name.
function Find-App([string]$ChildId, [string]$Wanted) {
    $list = Call "GET" "children/$ChildId/apps/"
    $apps = @($list.apps)
    foreach ($app in $apps) {
        if ($app.package_name -eq $Wanted) { return $app }
    }
    $found = @($apps | Where-Object { $_.label -like "*$Wanted*" })
    if ($found.Count -eq 1) { return $found[0] }
    if ($found.Count -gt 1) {
        $found | ForEach-Object { Write-Host ("  {0}  ({1})" -f $_.label, $_.package_name) }
        Stop-Here "Bir nechta ilova mos keldi. Paket nomini to'liq yozing."
    }
    if ($Wanted -like "*.*") { return @{ package_name = $Wanted; label = $Wanted } }
    Stop-Here "Bunday ilova topilmadi. Ro'yxat: $Self apps"
}

# Blocked and always-allowed apps are sent as one whole list; this changes one entry of it.
function Set-AppRule([string]$Wanted, [string]$Mode) {
    $child = Get-Child
    $app = Find-App $child.id $Wanted
    $rules = New-Object System.Collections.ArrayList
    foreach ($rule in @(Call "GET" "children/$($child.id)/app-rules/")) {
        if ($rule.package_name -ne $app.package_name) {
            [void]$rules.Add(@{ package_name = [string]$rule.package_name; label = [string]$rule.label; mode = [string]$rule.mode })
        }
    }
    if ($Mode) {
        $label = [string]$app.label
        if ($label.Length -gt 80) { $label = $label.Substring(0, 80) }
        [void]$rules.Add(@{ package_name = [string]$app.package_name; label = $label; mode = $Mode })
    }
    $saved = @(Call "PUT" "children/$($child.id)/app-rules/" $rules.ToArray())
    Write-Host ("{0}: {1} ({2})" -f $child.name, $app.label, $app.package_name)
    if ($Mode -eq "blocked") { Write-Host "  endi YOPIQ" }
    elseif ($Mode -eq "always") { Write-Host "  endi DOIM OCHIQ (limitga kirmaydi)" }
    else { Write-Host "  qoida olib tashlandi (oddiy kunlik limit)" }
    Write-Host ("  Jami qoidalar: {0}" -f $saved.Count)
}

function Show-Rule($Child) {
    $rule = Call "GET" "children/$($Child.id)/screen-rule/"
    $limit = "cheklovsiz"
    if ($null -ne $rule.daily_limit_minutes) { $limit = "{0} daqiqa" -f $rule.daily_limit_minutes }
    Write-Host ("  Kunlik limit: {0}" -f $limit)
    $locked = "yo'q"
    if ($rule.locked_until) { $locked = "{0} gacha" -f (Format-Time $rule.locked_until) }
    Write-Host ("  Qulf: {0}" -f $locked)
    Write-Host ("  Qoidalar versiyasi: {0}" -f $rule.version)
}

# --- Commands -----------------------------------------------------------------------------

switch ($Command.ToLower()) {

    "login" {
        if (-not $Value) { Stop-Here "Telefon raqamni yozing: $Self login +998901234567" }
        $sent = Send-Raw "POST" "auth/code/" @{ phone = $Value } ""
        if ($sent.Status -ne 200) { Stop-OnError $sent }
        $code = ""
        if ($sent.Data.debug_code) {
            $code = [string]$sent.Data.debug_code
        } else {
            Write-Host "Kod yuborildi. SMS hali ulanmagan bo'lsa, kod server jurnalida turadi."
            Write-Host "Boshqa PowerShell oynasida shu buyruq bilan ko'ring (oxirgi qatordagi 6 raqam):"
            Write-Host '  ssh famserver "journalctl -u family-api -n 40 --no-pager | grep SMS"'
            $code = Read-Host "Kod"
        }
        $verified = Send-Raw "POST" "auth/verify/" @{ phone = $Value; code = $code.Trim() } ""
        if ($verified.Status -ne 200) { Stop-OnError $verified }
        $state = @{ access = [string]$verified.Data.access; refresh = [string]$verified.Data.refresh; family = ""; child = "" }
        Save-State $state
        Write-Host ("Kirdingiz: {0}" -f $verified.Data.user.phone) -ForegroundColor Green
        Write-Host "Keyingi qadam: $Self status"
    }

    "logout" {
        $state = Read-State
        if ($state.access) { [void](Send-Raw "POST" "auth/logout/" $null $state.access) }
        if (Test-Path -LiteralPath $StateFile) { Remove-Item -LiteralPath $StateFile -Force }
        Write-Host "Chiqdingiz."
    }

    "family" {
        if (-not $Value) { Stop-Here "Oila nomini yozing: $Self family Xalilovlar" }
        $family = Call "POST" "families/" @{ name = $Value }
        $state = Read-State
        $state.family = [string]$family.id
        $state.child = ""
        Save-State $state
        Write-Host ("Oila yaratildi: {0} (tarif: {1})" -f $family.name, $family.plan.code) -ForegroundColor Green
        Write-Host "Keyingi qadam: $Self child <bola ismi>"
    }

    "child" {
        $family = Get-Family
        $state = Read-State
        if (-not $Value) {
            foreach ($item in @($family.children)) {
                $mark = " "
                if ($item.id -eq $state.child) { $mark = "*" }
                Write-Host ("{0} {1}" -f $mark, $item.name)
            }
            Write-Host "Yulduzcha: buyruqlar shu bola uchun ishlaydi. Boshqasini tanlash: $Self child <ism>"
            break
        }
        $chosen = $null
        foreach ($item in @($family.children)) {
            if ($item.name -eq $Value) { $chosen = $item }
        }
        if ($null -eq $chosen) {
            $chosen = Call "POST" "families/$($family.id)/children/" @{ name = $Value }
            Write-Host ("Bola qo'shildi: {0}" -f $chosen.name) -ForegroundColor Green
        } else {
            Write-Host ("Tanlandi: {0}" -f $chosen.name)
        }
        $state.child = [string]$chosen.id
        Save-State $state
        Write-Host "Keyingi qadam: $Self code"
    }

    "code" {
        $child = Get-Child
        $pairing = Call "POST" "children/$($child.id)/pairing-code/"
        Write-Host ""
        Write-Host ("  {0} uchun ulash kodi:   {1}" -f $child.name, $pairing.code) -ForegroundColor Green
        Write-Host ""
        Write-Host ("Kod {0} daqiqa ishlaydi. Uni bola telefonidagi ilovaga yozing," -f [int]($pairing.expires_in / 60))
        Write-Host "keyin shu yerda tasdiqlang: $Self approve"
    }

    "devices" {
        $child = Get-Child
        $devices = @(Call "GET" "children/$($child.id)/devices/")
        if ($devices.Count -eq 0) { Write-Host ("{0}: ulangan yoki kutayotgan telefon yo'q." -f $child.name) }
        foreach ($device in $devices) {
            $phone = "{0} {1}, Android {2}, ilova {3}" -f $device.manufacturer, $device.model, $device.os_version, $device.app_version
            Write-Host ("{0}: {1}, holat: {2}, oxirgi aloqa: {3}" -f $child.name, $phone, $device.status, (Format-Time $device.last_seen_at))
        }
    }

    "approve" {
        $child = Get-Child
        $waiting = @(Call "GET" "children/$($child.id)/devices/" | Where-Object { $_.status -eq "pending" })
        if ($waiting.Count -eq 0) { Stop-Here "Tasdiq kutayotgan telefon yo'q. Avval bola telefonida kodni yozing." }
        $device = $waiting[$waiting.Count - 1]
        Write-Host ("Ulanmoqchi: {0} {1}, Android {2}" -f $device.manufacturer, $device.model, $device.os_version)
        $answer = Read-Host ("Bu {0}ning telefonimi? Tasdiqlash uchun ha deb yozing" -f $child.name)
        if ($answer.Trim().ToLower() -ne "ha") { Stop-Here "Tasdiqlanmadi." }
        $approved = Call "POST" "devices/$($device.id)/approve/"
        Write-Host ("Tasdiqlandi: {0} {1} endi {2}ning telefoni." -f $approved.manufacturer, $approved.model, $child.name) -ForegroundColor Green
    }

    "disconnect" {
        $child = Get-Child
        $active = @(Call "GET" "children/$($child.id)/devices/" | Where-Object { $_.status -eq "active" })
        if ($active.Count -eq 0) { Stop-Here "Ulangan telefon yo'q." }
        $device = $active[$active.Count - 1]
        $answer = Read-Host ("{0} {1} uzilsinmi? Uzish uchun ha deb yozing" -f $device.manufacturer, $device.model)
        if ($answer.Trim().ToLower() -ne "ha") { Stop-Here "Uzilmadi." }
        [void](Call "DELETE" "devices/$($device.id)/")
        Write-Host "Telefon uzildi. Bola ilovasi bir necha daqiqada ulash ekraniga qaytadi."
    }

    "status" {
        $family = Get-Family
        Write-Host ("Oila: {0}   tarif: {1}" -f $family.name, $family.plan.code)
        foreach ($member in @($family.members)) {
            Write-Host ("  katta: {0} {1} ({2})" -f $member.full_name, $member.phone, $member.role)
        }
        foreach ($item in @($family.children)) {
            $paired = "telefon ulanmagan"
            if ($item.is_paired) { $paired = "telefon ulangan, oxirgi aloqa: {0}" -f (Format-Time $item.last_seen_at) }
            $paired = "{0}, ball: {1}" -f $paired, $item.points_balance
            Write-Host ("  bola: {0}, {1}" -f $item.name, $paired)
        }
        if (@($family.children).Count -gt 0) {
            $child = Get-Child
            Write-Host ("{0} uchun qoidalar:" -f $child.name)
            Show-Rule $child
            foreach ($rule in @(Call "GET" "children/$($child.id)/app-rules/")) {
                $what = "yopiq"
                if ($rule.mode -eq "always") { $what = "doim ochiq" }
                Write-Host ("  {0}: {1} ({2})" -f $what, $rule.label, $rule.package_name)
            }
        } else {
            Write-Host "Keyingi qadam: $Self child <bola ismi>"
        }
    }

    "limit" {
        if (-not $Value) { Stop-Here "Daqiqani yozing: $Self limit 120   (cheklovsiz: $Self limit off)" }
        $child = Get-Child
        $minutes = $null
        if ($Value.ToLower() -ne "off") {
            $number = 0
            if (-not [int]::TryParse($Value, [ref]$number) -or $number -lt 0 -or $number -gt 1440) {
                Stop-Here "Daqiqa 0 dan 1440 gacha son bo'lishi kerak, yoki off."
            }
            $minutes = $number
        }
        [void](Call "PATCH" "children/$($child.id)/screen-rule/" @{ daily_limit_minutes = $minutes })
        Write-Host ("{0}:" -f $child.name)
        Show-Rule $child
    }

    "lock" {
        $child = Get-Child
        $number = 60
        if ($Value -and (-not [int]::TryParse($Value, [ref]$number) -or $number -lt 1 -or $number -gt 1440)) {
            Stop-Here "Daqiqa 1 dan 1440 gacha son bo'lishi kerak: $Self lock 30"
        }
        $until = (Get-Date).ToUniversalTime().AddMinutes($number).ToString("yyyy-MM-ddTHH:mm:ssZ")
        [void](Call "PATCH" "children/$($child.id)/screen-rule/" @{ locked_until = $until })
        Write-Host ("{0}: telefon {1} daqiqaga qulflandi." -f $child.name, $number)
        Show-Rule $child
    }

    "unlock" {
        $child = Get-Child
        [void](Call "PATCH" "children/$($child.id)/screen-rule/" @{ locked_until = $null })
        Write-Host ("{0}: qulf ochildi." -f $child.name)
        Show-Rule $child
    }

    "apps" {
        $child = Get-Child
        $list = Call "GET" "children/$($child.id)/apps/"
        $apps = @($list.apps)
        if ($apps.Count -eq 0) { Stop-Here "Ilovalar ro'yxati hali kelmagan. Bola telefoni ulangach bir daqiqa kuting." }
        foreach ($app in $apps) {
            $what = "        "
            if ($app.mode -eq "blocked") { $what = "YOPIQ   " }
            if ($app.mode -eq "always") { $what = "OCHIQ   " }
            Write-Host ("{0}{1}  ({2})" -f $what, $app.label, $app.package_name)
        }
        Write-Host ("Jami {0} ta ilova. Ro'yxat yangilangan: {1}" -f $apps.Count, (Format-Time $list.updated_at))
    }

    "block" {
        if (-not $Value) { Stop-Here "Ilovani yozing: $Self block youtube" }
        Set-AppRule $Value "blocked"
    }

    "allow" {
        if (-not $Value) { Stop-Here "Ilovani yozing: $Self allow telegram" }
        Set-AppRule $Value "always"
    }

    "free" {
        if (-not $Value) { Stop-Here "Ilovani yozing: $Self free youtube" }
        Set-AppRule $Value ""
    }


    # --- Tasks and their review (0.8.0) ---------------------------------------------------------

    "templates" {
        $templates = @(Call "GET" "task-templates/")
        $n = 0
        foreach ($template in $templates) {
            $n++
            $photo = ""
            if ($template.requires_photo) { $photo = ", rasm bilan" }
            Write-Host ("{0,3}. {1}  (+{2} ball, +{3} daq{4})" -f $n, $template.title_uz, $template.points, $template.bonus_minutes, $photo)
        }
        Write-Host "Shablondan vazifa berish: $Self tmpl 3"
    }

    { $_ -in @("task", "tmpl") } {
        if (-not $Value) { Stop-Here "Vazifani yozing: $Self task ""Xonani yig'ish"" 10   yoki shablondan: $Self tmpl 3" }
        $child = Get-Child
        $family = Get-Family
        $body = @{ child = [string]$child.id }
        if ($Command.ToLower() -eq "tmpl") {
            $templates = @(Call "GET" "task-templates/")
            $n = 0
            if (-not [int]::TryParse($Value, [ref]$n) -or $n -lt 1 -or $n -gt $templates.Count) {
                Stop-Here "Shablon raqami 1 dan $($templates.Count) gacha: $Self templates"
            }
            $body["template"] = [string]$templates[$n - 1].id
        } else {
            $body["title"] = $Value
            $body["requires_photo"] = ($Value3.ToLower() -ne "rasmsiz")
            if ($Value2) {
                $points = 0
                if (-not [int]::TryParse($Value2, [ref]$points) -or $points -lt 0 -or $points -gt 1000) {
                    Stop-Here "Ball 0 dan 1000 gacha son bo'lishi kerak."
                }
                $body["points"] = $points
            }
        }
        $task = Call "POST" "families/$($family.id)/tasks/" $body
        $photo = "rasm bilan"
        if (-not $task.requires_photo) { $photo = "rasmsiz" }
        Write-Host ("{0}ga vazifa berildi: {1} (+{2} ball, +{3} daq, {4})" -f $child.name, $task.title, $task.points, $task.bonus_minutes, $photo) -ForegroundColor Green
        Write-Host "Bola telefonida 30 soniya ichida chiqadi (Birga ilovasi ochiq bo'lsa)."
    }

    "tasks" {
        $child = Get-Child
        $day = Call "GET" "children/$($child.id)/day/"
        $tasks = @($day.tasks)
        if ($tasks.Count -eq 0) { Write-Host ("{0}: bugun ({1}) vazifa yo'q. Berish: $Self task <nom>" -f $child.name, $day.date); break }
        Write-Host ("{0}ning vazifalari, {1}:" -f $child.name, $day.date)
        foreach ($task in $tasks) {
            $state = "bajarilmagan"
            if ($task.submission) {
                switch ($task.submission.status) {
                    "pending" { $state = "TEKSHIRISH KUTILMOQDA ($Self review)" }
                    "approved" { $state = "tasdiqlangan (+{0} ball)" -f $task.submission.points_awarded }
                    "rejected" { $state = "qaytarilgan" }
                }
            }
            Write-Host ("  {0} (+{1} ball): {2}" -f $task.title, $task.points, $state)
        }
    }

    "review" {
        $family = Get-Family
        $pending = @(Call "GET" "families/$($family.id)/submissions/")
        $state = Read-State
        $state.review = @($pending | ForEach-Object { [string]$_.id })
        Save-State $state
        if ($pending.Count -eq 0) { Write-Host "Tekshirish kutayotgan topshiriq yo'q."; break }
        $n = 0
        foreach ($item in $pending) {
            $n++
            $photo = "rasmsiz"
            if ($item.photo_url) { $photo = "rasm bor: $Self photo $n" }
            Write-Host ("{0,3}. {1}: {2} ({3}, {4})" -f $n, $item.child_name, $item.task_title, (Format-Time $item.submitted_at), $photo)
        }
        Write-Host "Tasdiqlash: $Self ok 1    Qaytarish: $Self no 1 ""izoh"""
    }

    "photo" {
        $id = Pick-Saved "review" $Value "review"
        $out = Join-Path ([Environment]::GetFolderPath("Desktop")) ("birga-rasm-{0}.jpg" -f $Value)
        $state = Read-State
        $done = $false
        foreach ($try in 1..2) {
            try {
                $request = @{ Uri = ($Api + "submissions/$id/photo/"); Headers = @{ Authorization = "Bearer $($state.access)" } }
                Invoke-WebRequest @request -OutFile $out -UseBasicParsing -TimeoutSec 60
                $done = $true
                break
            } catch {
                $failed = $_.Exception.Response
                if ($null -eq $failed) { Stop-Here ("Serverga ulanib bo'lmadi: " + $_.Exception.Message) }
                $status = [int]$failed.StatusCode
                if ($status -eq 404) { Stop-Here "Rasm saqlanmagan: rasmlar 7 kundan keyin o'chiriladi." }
                if ($status -ne 401 -or $try -eq 2) { Stop-Here "Rasmni yuklab bo'lmadi (server javobi $status)." }
                [void](Call "GET" "me/")  # gets a fresh sign-in token
                $state = Read-State
            }
        }
        if ($done) {
            Write-Host ("Rasm saqlandi: {0} ({1} KB)" -f $out, [int]((Get-Item $out).Length / 1024))
            Start-Process $out
        }
    }

    "ok" {
        $id = Pick-Saved "review" $Value "review"
        $done = Call "POST" "submissions/$id/approve/" @{ note = $Value2 }
        Write-Host ("Tasdiqlandi: {0}. {1}ga +{2} ball, +{3} daqiqa ekran vaqti." -f $done.task_title, $done.child_name, $done.points_awarded, $done.bonus_minutes_awarded) -ForegroundColor Green
    }

    "no" {
        $id = Pick-Saved "review" $Value "review"
        $done = Call "POST" "submissions/$id/reject/" @{ note = $Value2 }
        Write-Host ("Qaytarildi: {0}. Bola izohni ko'radi va qayta topshira oladi." -f $done.task_title)
    }

    # --- Points and rewards -----------------------------------------------------------------------

    "rewards" {
        $child = Get-Child
        $data = Call "GET" "children/$($child.id)/rewards/"
        $rewards = @($data.rewards)
        $state = Read-State
        $state.rewards = @($rewards | ForEach-Object { [string]$_.id })
        Save-State $state
        Write-Host ("{0}: {1} ball" -f $child.name, $data.points_balance)
        $n = 0
        foreach ($reward in $rewards) {
            $n++
            $what = "yana {0} ball kerak" -f $reward.points_needed
            if ($reward.status -eq "reached") { $what = "YETDI: berish $Self give $n" }
            if ($reward.status -eq "given") { $what = "berilgan" }
            Write-Host ("{0,3}. {1} ({2} ball): {3}" -f $n, $reward.title, $reward.cost_points, $what)
        }
        if ($rewards.Count -eq 0) { Write-Host "Sovg'a yo'q. Qo'shish: $Self reward ""Velosiped"" 200" }
    }

    "reward" {
        $cost = 0
        if (-not $Value -or -not [int]::TryParse($Value2, [ref]$cost) -or $cost -lt 1) {
            Stop-Here "Sovg'a nomi va balini yozing: $Self reward ""Velosiped"" 200"
        }
        $child = Get-Child
        $reward = Call "POST" "children/$($child.id)/rewards/" @{ title = $Value; cost_points = $cost }
        Write-Host ("{0} uchun sovg'a qo'shildi: {1} ({2} ball, yana {3} ball kerak)" -f $child.name, $reward.title, $reward.cost_points, $reward.points_needed) -ForegroundColor Green
    }

    "give" {
        $id = Pick-Saved "rewards" $Value "rewards"
        $reward = Call "POST" "rewards/$id/give/"
        Write-Host ("Sovg'a berildi: {0}. {1} ball sarflandi." -f $reward.title, $reward.cost_points) -ForegroundColor Green
    }

    "points" {
        $amount = 0
        if (-not [int]::TryParse($Value, [ref]$amount) -or $amount -eq 0) { Stop-Here "Ballni yozing: $Self points 20   yoki ayirish: $Self points -10" }
        $child = Get-Child
        [void](Call "POST" "children/$($child.id)/points/" @{ amount = $amount; note = $Value2 })
        $data = Call "GET" "children/$($child.id)/rewards/"
        Write-Host ("{0}: endi {1} ball" -f $child.name, $data.points_balance)
    }

    # --- Location, alerts, screen time ---------------------------------------------------------------

    "where" {
        $child = Get-Child
        $data = Call "GET" "children/$($child.id)/location/"
        $point = $data.location
        if ($null -eq $point) { Stop-Here "Joylashuv hali kelmagan. Bola telefonida joylashuvga ruxsat berilganini tekshiring; nuqta har 10 daqiqada keladi." }
        $map = "https://maps.google.com/?q={0},{1}" -f ([string]$point.latitude).Replace(",", "."), ([string]$point.longitude).Replace(",", ".")
        $extra = ""
        if ($null -ne $point.accuracy_m) { $extra = ", aniqlik {0} m" -f $point.accuracy_m }
        if ($null -ne $point.battery_percent) { $extra = $extra + (", batareya {0}" -f $point.battery_percent) + "%" }
        $sos = ""
        if ($point.is_sos) { $sos = "  (SOS paytida)" }
        Write-Host ("{0}: {1}{2}{3}" -f $child.name, (Format-Time $point.recorded_at), $extra, $sos)
        Write-Host ("  Xarita: {0}" -f $map)
        if ($Value.ToLower() -eq "open") { Start-Process $map }
    }

    "alerts" {
        $family = Get-Family
        $data = Call "GET" "families/$($family.id)/alerts/"
        $alerts = @($data.alerts)
        if ($alerts.Count -eq 0) { Write-Host "Ogohlantirish yo'q."; break }
        $names = @{ sos = "SOS"; device_silent = "telefon jim qoldi"; device_back = "telefon yana aloqada";
            protection_off = "himoya o'chirildi"; uninstall_attempt = "ilovani o'chirishga urinish" }
        foreach ($alert in ($alerts | Select-Object -First 20)) {
            $kind = $names[[string]$alert.kind]
            if (-not $kind) { $kind = [string]$alert.kind }
            $new = " "
            if (-not $alert.seen_at) { $new = "*" }
            $detail = ""
            if ($alert.data.detail) { $detail = " ({0})" -f $alert.data.detail }
            Write-Host ("{0} {1}  {2}: {3}{4}" -f $new, (Format-Time $alert.created_at), $alert.child_name, $kind, $detail)
        }
        [void](Call "POST" "families/$($family.id)/alerts/seen/")
        Write-Host "Yulduzcha: yangi. Hammasi ko'rildi deb belgilandi."
    }

    "usage" {
        $child = Get-Child
        $path = "children/$($child.id)/usage/"
        if ($Value) { $path = $path + "?date=" + $Value }
        $data = Call "GET" $path
        Write-Host ("{0}, {1}: jami {2} (yangilangan: {3})" -f $child.name, $data.date, (Format-Minutes $data.total_seconds), (Format-Time $data.updated_at))
        foreach ($app in (@($data.apps) | Select-Object -First 15)) {
            Write-Host ("  {0,-12} {1}" -f (Format-Minutes $app.seconds), $app.label)
        }
        if (@($data.apps).Count -eq 0) { Write-Host "  Hali ma'lumot yo'q: telefon uni har 15 daqiqada yuboradi." }
    }

    default {
        Write-Host "Ota-ona amallari (ota-ona ilovasi bo'lguncha). Har biri oldiga shuni yozing:"
        Write-Host "  $Self <buyruq>"
        Write-Host ""
        Write-Host "  login +998901234567   kirish (SMS kod bilan)"
        Write-Host "  status                oila, bolalar, telefon va qoidalar"
        Write-Host "  family <nom>          oila yaratish (bir kishi bitta oila yaratadi)"
        Write-Host "  child [ism]           bolalar ro'yxati; ism bilan: tanlash yoki yangi bola qo'shish"
        Write-Host "  code                  bola telefonini ulash uchun 6 raqamli kod"
        Write-Host "  approve               kutayotgan telefonni tasdiqlash"
        Write-Host "  devices               bolaning telefonlari"
        Write-Host "  disconnect            telefonni uzish"
        Write-Host "  limit <daqiqa|off>    kunlik ekran vaqti"
        Write-Host "  lock [daqiqa]         telefonni hozir qulflash (standart 60 daqiqa)"
        Write-Host "  unlock                qulfni ochish"
        Write-Host "  apps                  bola telefonidagi ilovalar"
        Write-Host "  block <ilova>         ilovani yopish (nomining bir qismi yoki paket nomi)"
        Write-Host "  allow <ilova>         doim ochiq, limitga kirmaydi"
        Write-Host "  free <ilova>          qoidani olib tashlash"
        Write-Host ""
        Write-Host "  templates             tayyor vazifalar (20 ta)"
        Write-Host "  task <nom> [ball] [rasmsiz]   vazifa berish"
        Write-Host "  tmpl <raqam>          shablondan vazifa berish"
        Write-Host "  tasks                 bolaning bugungi vazifalari"
        Write-Host "  review                tekshirish kutayotgan topshiriqlar (raqamlangan)"
        Write-Host "  photo <raqam>         topshiriq rasmini ochish"
        Write-Host "  ok <raqam>            tasdiqlash: ball va bonus daqiqa beriladi"
        Write-Host "  no <raqam> [izoh]     qaytarish"
        Write-Host "  rewards               ball va sovg'alar (raqamlangan)"
        Write-Host "  reward <nom> <ball>   sovg'a qo'shish"
        Write-Host "  give <raqam>          sovg'ani berish (ball sarflanadi)"
        Write-Host "  points <son> [izoh]   ball qo'shish yoki ayirish (-10)"
        Write-Host "  where [open]          oxirgi joylashuv; open: xaritada ochish"
        Write-Host "  alerts                SOS va boshqa ogohlantirishlar"
        Write-Host "  usage [sana]          ekran vaqti ilovalar bo'yicha (sana: 2026-12-01)"
        Write-Host ""
        Write-Host "  logout                chiqish"
    }
}
