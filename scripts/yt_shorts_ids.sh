#!/bin/bash
# Pokreni dok je na telefonu otvoren Shorts u YouTube aplikaciji.
# Ispisuje ID-eve elemenata na ekranu; one sa "reel"/"shorts" dodaj u SHORTS_IDS u ShortsGuardService.kt.
adb exec-out uiautomator dump /dev/tty 2>/dev/null | grep -o 'resource-id="com.google.android.youtube:id/[^"]*"' | sort | uniq -c | sort -rn | head -60
