#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"
java Setup.java preflight
exec java @user_jvm_args.txt @libraries/net/neoforged/neoforge/21.1.262/unix_args.txt nogui
