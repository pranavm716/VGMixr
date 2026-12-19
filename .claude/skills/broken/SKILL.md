---
name: broken
description: Fix tracks flagged in the VGMixr app as playing the wrong source, or whose source broke. Pulls the reports from the phone, opens the review tool on its Broken tab, suggests replacements, and after the user picks and rebuilds, checks the diff and ships it to the phone. Use when the user types /broken or says they flagged a track, a track plays the wrong song, or a source is broken.
---

# Fix broken and wrong sources

The user flagged a track in the app and wants its source fixed with as few steps as possible. They choose the video by ear in the browser; do everything else for them. Formats and rules: `docs/broken.md`.

## 1. Pull and open

Run these two at the same time (Bash tool, from the repo root):

- Pull the phone's reports: `cd pipeline && uv run python -m vgmixr_pipeline.broken`
- See if the review tool already runs: `curl -s -m 5 -o /dev/null -w '%{http_code}' http://127.0.0.1:8765/api/state`

If the pull fails, show its message, ask the user to plug the phone in with USB debugging on, and stop: the last pull may be out of date. If it reports 0 broken videos and 0 wrong-source reports, say so and stop.

If the tool answered 200, reuse it (it rereads the pulled files on every load). Otherwise start it with `run_in_background` and note the task id:

`cd pipeline && PYTHONIOENCODING=utf-8 uv run python -m vgmixr_pipeline.catalog.review`

Never start a second one on the port. If it exits saying there is no `draft.json`, run `uv run python -m vgmixr_pipeline.catalog --cached-only` and start it again. Wait until it answers, not for a fixed time:

`timeout 110 bash -c 'until curl -sf -m 5 -o /dev/null http://127.0.0.1:8765/api/state; do sleep 1; done'`

Then open the tab with the PowerShell tool: `Start-Process "http://127.0.0.1:8765/#broken"`

## 2. Suggest a replacement

Read `http://127.0.0.1:8765/api/broken`. For each report with status `needs-fix`, read `/api/tracks/<track.id>` (the report's `track.id`, not `trackId`). Only GET here: decisions are the user's, made in the page.

For each, tell the user in a line or two: the title, what was reported (`wrong` with where they heard it, `no-audio` or `unavailable`), and the one or two most promising candidates other than the reported video, by title and channel, with the reason. Compare a candidate's length with the track's `durationMs` (album tracks usually loop twice, so a rip may differ), and watch for titles that name another track, version or remix. These are guesses from metadata: say that the user's ear decides. If no candidate looks right, suggest a search query or pasting a link.

If a report's `track` is null, or its status is `fixed`, say what that means instead (`docs/broken.md`, "Reports and tracks").

End with what to do in the page:

1. Click the report, then **Open track**.
2. Press ▶ on the candidates, then **Replace with this** on the right one (shown for wrong reports; for a broken video, **Reject** it, **App check** another candidate and **Accept** it).
3. Press **Rebuild**, then say "done" here.

Then stop and wait for the user.

## 3. After "done"

Check `git diff --stat` and `git diff catalog/manifest.json pipeline/data/`:

- Each track they fixed no longer has the reported video as a source, and has at least one source.
- Nothing else changed apart from `generatedAt`. If other tracks changed or left the manifest, show them and stop: see the catalog gotchas in `CLAUDE.md`.
- If `pipeline/data/overrides.json` changed but the manifest didn't, Rebuild wasn't pressed. Run it for them through the tool (it uses the cache only), then look at the diff again: `curl -s -m 400 -H 'Content-Type: application/json' -d '{}' http://127.0.0.1:8765/api/rebuild`. If neither changed, the pick wasn't saved; say so.
- The app can play each new video. If `/api/tracks/<id>` has no check for it, run one: `curl -s -m 90 -H 'Content-Type: application/json' -d '{"videoId":"<id>"}' http://127.0.0.1:8765/api/app-check`. Anything but `plays` means they should pick another video.

Summarize old video → new video per track. Then ask, in one question, whether to commit the fix and install it on the phone. Once they agree:

- Commit only `catalog/manifest.json` and the changed files in `pipeline/data/`, on the current step's branch, or on a new branch if on `main`. Message like "Fix wrong source: HGSS Ending Theme". Push or open a PR only if asked.
- Build with `./gradlew assembleDebug`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk` (adb's path is in `CLAUDE.md`; never uninstall, it deletes user data). Check that the phone isn't playing or in use for VGMixr first, since an install stops playback.
- Open the app so it imports the new catalog (`adb shell monkey -p io.github.pranavm716.vgmixr 1`), then pull again: the app drops a report once its fix is imported. If one is still there, pull once more after the import has finished before calling it a failure.

Finally stop the review tool by its task id, but only if this session started it. Leave it running if the user is still using it.
