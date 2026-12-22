# AGENTS.md — rime-trime-taigi 維護規則

寫台文 Trime（Siá Tâi-bûn；舊名：拍台文）：[osfans/trime](https://github.com/osfans/trime) 的台語特化分支。
App ID `com.soanseng.phahtaibun`（可與官方同文並存）。網站 <https://taigi.anatomind.com>。

## Remotes 與版本

- `origin` = `soanseng/rime-trime-taigi`（發布用）
- `upstream` = `osfans/trime`（default branch `develop`）
- 我們的版號 `v1.x`（1.0.0 起；之前 `v0.1.x`）；上游 base 目前 `v3.3.13`（2026-11 merge `v3.3.13`；舊 merge-base `e09ac711`）
- 本 repo 在 GitHub 是 `fork:false`：**沒有**原生「forked from」橫幅，跨 repo compare/PR 已實測 404 — 血緣證明靠 README 聲明＋完整 git 歷史，**勿依賴 GitHub fork network 功能**（compare、跨 repo PR、fork 同步皆不可用）

## 常態工作樹狀態（判讀，勿誤殺）

`app/src/main/jni/librime-lua-deps` **目前 checkout** 帶有髒污（lua.patch 套用結果 — 這是當前狀態描述，非永久保證）：

- `M lua5.4/liolib.c`（+2 −1）＝ [`patches/lua.patch`](patches/lua.patch) 已套用 — 修 NDK 舊平台（API <24 且 32 位元）的 `fseeko` 連結。`app/build.gradle.kts` 的 `applyUpstreamLuaPatch` 會在 `configureCMake*` 前以 `git apply`（已套用則忽略失敗）冪等套用；這份髒污就是套用結果，submodule 被重置後下次 build 會再套上。
- `lua5.4/liolib.c.rej`（若有）＝ 重複套用的殘骸。判讀：內容與 lua.patch 同一 hunk、且 `liolib.c` 已含 `ANDROID_PLATFORM` guard（約 118 行）→ 可刪；**內容不同或 guard 不在 → 停下調查，先備份再動**。

任何更新動作前先 `git status` 盤點；**禁止**對 submodule `reset --hard` 或直接覆寫未查明的髒污。

## 上游更新 runbook

1. `git status` — 除已知 `liolib.c` 髒污外必須乾淨；`.rej` 先按上文判讀，並備份 submodule 髒污：`git -C app/src/main/jni/librime-lua-deps diff > /tmp/lua-deps.dirty.patch`
2. `git fetch upstream --tags`
3. 挑 **release tag**（`v3.3.x`），**勿併 `develop` 尖端**；先 `git log --oneline HEAD..<tag>` 預覽內容
4. `git merge <tag>` — 用 merge，**禁 rebase**（`main` 已發布、`v0.1.x` tag 存在，改寫歷史會炸 release）
5. 解衝突（熱點見下表）
6. `git submodule update --init --recursive` — checkout 定點時會**嘗試**清掉 lua.patch 髒污（不保證安全清除）；若因髒污擋住而失敗，確認步驟 1 備份存在後才 `git -C app/src/main/jni/librime-lua-deps checkout -- lua5.4/liolib.c` 再重試（清掉沒關係：build 時 `applyUpstreamLuaPatch` 會重新套用）
7. 檢查上游是否已自行修掉：
   `grep -n ANDROID_PLATFORM app/src/main/jni/librime-lua-deps/lua5.4/liolib.c`
   沒修就重套：
   `(cd app/src/main/jni/librime-lua-deps && patch -p1 < ../../../../../patches/lua.patch)`
   套完確認：無新增 `.rej`、`git -C … diff --stat` 為 +2 −1
8. `./script/sync_taigi_assets.sh` — 以 `uv run` 執行（需 [uv](https://docs.astral.sh/uv/)）；需本地 rime-phah-taibun checkout（`PHAH_REPO=` 改路徑；非 Debian 系加 `PHAH_COMMON_LICENSES=`）。拍台文 repo 相關路徑有未 commit 變更時會拒絕同步；成功後更新 `taigi-assets.lock`（記錄拍台文／rime-liur commit）
   **輸出落在 tracked 的 `app/src/main/assets/shared/` — 未 commit 的變更不會進 tag**
9. `./gradlew assembleDebug` ＋實機煙霧測試（台語／注音／嘸蝦米三方案＋拍台文功能列）
10. **commit 全部**（merge、衝突解法、同步後的 assets）
11. 同步文檔基準：README「分支自 … v3.3.12」字樣與 repo description 改成新 base：
    `gh api -X PATCH repos/soanseng/rime-trime-taigi -f description='…' -f homepage='https://taigi.anatomind.com'`
12. 把 `gradle.properties` 的 `taigiVersion` 改成 `1.<m>.<n>` 並 commit，再 `git tag v1.<m>.<n> && git push origin main v1.<m>.<n>` — **禁用 `--tags`**：步驟 2 的 `fetch upstream --tags` 會把上游 `v3.3.x`／`nightly` 帶進本機，`--tags` 會把它們全推上 origin 污染 tag 列表 → GitHub 開 Release（notes 註明對應上游 base）

## 衝突熱點

| 檔案 | 原因 |
|---|---|
| `app/src/main/assets/shared/trime.yaml` | 我們的鍵盤版面 vs 上游主題改動 |
| `app/src/main/res/values*/strings.xml` | `taigi_*` 字串 vs 上游新字串（`values`／`values-zh`／`values-nan`）。本 fork 刪掉 `values-zh-rCN`、`values-zh-rTW` 改名 `values-zh`（任何中文手機攏顯示繁體）：上游改 `values-zh-rTW` → 手動搬去 `values-zh`；上游改 `values-zh-rCN` → 刪除衝突照接受刪除；上游新字串愛補 `values-nan` 台文 |
| `DataManager` | `SCHEMA_LIST_CUSTOM_PATCH`（預裝方案清單） |
| 主題 yaml | 主題由 rime-phah-taibun 烘焙，顯示文字自動轉台灣繁體；上游新主題文字毋免手改，重跑同步 |
| `FontManager` | 字型揣 `rime/fonts/` 揣無才揣 `shared/fonts/`（APK 內附原版芫荽，`script/fetch_iansui.sh` 釘版本＋sha256） |
| `luna_pinyin{,_simp,_tw}`／`stroke.schema.yaml` | 原本 symlink 去 `app/data/rime/*` submodule；本 fork 改做實體檔，開關狀態改繁體（半形/全形、漢字/簡化字）。submodule 更新時愛手動對照這 4 檔 |

## 紀律

- 台語資產全部由 `sync_taigi_assets.sh` 從 rime-phah-taibun 產出 — 上游 merge 後**必重跑**，並 commit 其輸出（含 `taigi-assets.lock`）
- emoji／嘸蝦米的 OpenCC 資料在 `app/src/main/taigi-opencc/`（同步產出），由 `installOpenCCData` 複製進 `assets/shared/opencc`；不要直接放進後者，建置會清掉
- 發版前先 `make check-taigi-sync`：拍台文 repo 自上次同步後若有 schema／lua／opencc／打包相關 commit，會列出並失敗 → 先重跑同步
- tag 前置條件：`git status` 乾淨（僅容忍已知 `liolib.c` 髒污）＋ 實機煙霧通過
- 版本各自獨立：上游 `v3.3.x`、本 repo `v1.x`（`taigiVersion`＝tag，`versionCode`＝200000000＋major×10000000＋minor×100000＋patch×100＋stage（alpha.N＝N、beta.N＝40＋N、rc.N＝80＋N、正式＝99；見 app/build.gradle.kts），必須遞增；beta tag 寫 `v1.<m>.<n>-beta.<k>`）；release notes 記錄對應 base
- `CHANGELOG.md` 頂端「拍台文 fork」段每版補一條
- Release CI 前提（2026-10-02 驗證）：repo 需設 4 個 secrets — `SIGNING_KEY`（release keystore 檔案 `base64 -w0`）、`KEY_STORE_PASSWORD`、`ALIAS`、`KEY_PASSWORD`；缺任一則 `packageRelease` 讀不到 store 而失敗。`release-ci.yml` 需 `permissions: contents: write`，否則 `GITHUB_TOKEN` 建 Release 得 `403 Resource not accessible by integration`。Signer 必須與既有 APK 一致（`apksigner verify --print-certs` SHA-256 比對），換 key 會斷升級
