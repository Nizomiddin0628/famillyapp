# Shared by set-sms.sh and set-telegram.sh (sourced, not run): change some lines of .env and
# nothing else, restart the API. Nobody opens .env in an editor.

fail() {
    echo "STOP: $*" >&2
    exit 1
}

env_get() {  # the value of one line of .env ("" when it is not there)
    { grep -m1 "^$1=" "$ENV_FILE" || true; } | cut -d= -f2-
}

env_save() {  # env_save KEY=VALUE ...: those lines rewritten, every other line checked to stay as it was
    local tmp pair key patterns=()
    for pair in "$@"; do
        key="${pair%%=*}"
        [[ "$key" =~ ^[A-Z_]+$ ]] || fail "bad setting name: $key"
        [[ "$pair" != *$'\n'* ]] || fail "a value of $key has a line break"
        patterns+=(-e "^$key=")
    done
    tmp="$(mktemp "$APP/.env.new.XXXXXX")"  # mode 600, in the same folder
    trap "rm -f '$tmp'" EXIT
    { grep -v "${patterns[@]}" "$ENV_FILE" || true; } > "$tmp"
    printf '%s\n' "$@" >> "$tmp"
    if ! diff -q <(grep -v "${patterns[@]}" "$ENV_FILE" || true) <(grep -v "${patterns[@]}" "$tmp" || true) >/dev/null; then
        fail "the new file would differ in other lines too; .env was not changed"
    fi
    chown --reference="$ENV_FILE" "$tmp"
    chmod --reference="$ENV_FILE" "$tmp"
    mv "$tmp" "$ENV_FILE"
    trap - EXIT
}

restart_api() {
    if ! command -v systemctl >/dev/null || ! systemctl cat family-api >/dev/null 2>&1; then
        echo "The family-api service is not installed here; nothing was restarted."
        return
    fi
    systemctl restart family-api
    local health=""
    for _ in 1 2 3 4 5 6 7 8 9 10; do
        sleep 1
        if health="$(curl -fsS "http://127.0.0.1:${PORT:-8020}/health/" 2>/dev/null)"; then
            break
        fi
    done
    [[ -n "$health" ]] || fail "family-api does not answer after the restart: journalctl -u family-api -n 50 --no-pager"
    echo "family-api restarted: $health"
}
