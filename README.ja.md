<p align="center">
  <img src="docs/icon.svg" width="84" height="84" alt="">
</p>

<h1 align="center">LongIntervalCamera</h1>

<p align="center">
  <a href="README.md">English</a> · 日本語 · <a href="https://github.com/shiromatz/android-interval-timer-camera/releases/latest">最新版のAPK</a>
</p>

花が開くまでの1時間も、庭の季節の移り変わりも、Androidスマートフォンの背面カメラで定点撮影できます。撮影間隔は最短1秒から、数日おきまで設定できます。一連の撮影をセッションとしてまとめ、JPEG画像とCSVログを保存します。

| 新しい撮影 | 撮影中 | 画像一覧 |
| :---: | :---: | :---: |
| ![今すぐ撮影を始め、1分ごとに30分間で約31枚撮る設定](docs/screenshots/ja/setup.png) | ![最新の花の写真、次の撮影までの残り時間、目標30枚のうち15枚を保存した状態](docs/screenshots/ja/capture.png) | ![花が開く様子を新しい順に並べた15枚の写真](docs/screenshots/ja/photos.png) |

*準備画面はv1.5.0、撮影中と画像一覧の画面はv1.4.1です。いずれもAndroid 15エミュレーターで撮影しました。[花の写真](#ライセンス)と時刻は説明用のサンプルです。*

## すぐ試す

1. Android端末で [GitHub Releases](https://github.com/shiromatz/android-interval-timer-camera/releases/latest) を開き、`LongIntervalCamera-release.apk` をダウンロードします。
2. APKを開きます。Androidに許可を求められたら、ファイルを開いたアプリからのインストールを許可します。
3. LongIntervalCameraをインストールして開きます。[初期設定](#使い方)では、1分ごとに30分間撮影します。

PCにダウンロードした場合は、端末をUSB接続してADBでインストールすることもできます。

```powershell
adb install -r LongIntervalCamera-release.apk
```

## 主な機能

- 今すぐ撮影を始めるか、開始日時を予約できます。終了条件は期間・日時・保存枚数・手動の4種類です。
- 試し撮りで構図と1枚の容量を確認し、露出・ピント・ホワイトバランスを個別に固定できます。保存先フォルダ名、JPEG品質、電池残量と空き容量の下限も設定できます。
- 通知から進み具合の確認、一時停止、再開ができます。撮影中は黒画面にして明るさを抑えられます。
- 撮影ごとに画像を一覧で確認し、選んで共有・削除できます。ログは失敗・見送りに絞り込んだり、CSVで共有したりできます。
- テーマは端末に合わせる・ライト・ダークから選べます。端末の言語が日本語なら日本語、それ以外は英語で表示します。

## 対象環境

- Android 8.0以上
- 背面カメラ搭載端末

## 使い方

1. `試し撮り` で構図を確認し、[固定する項目](#試し撮りの撮影条件を固定する)を選んで `完了` を押します。画像は保存されませんが、JPEG品質が同じ間は、この1枚の容量をもとに必要な空き容量を計算します。
2. 画面上部の文で、開始・撮影間隔・[終了条件](#撮影終了条件を選ぶ)のうち、変えたい値をタップします。数値を入力するか候補から選び、`決定` を押します。全角数字も使えます。日時はカレンダーと時計からも選べます。
3. [画面と電力](#画面と電力)でモードを選びます。枚数と必要容量の目安、終了予定を確認し、端末の警告が出ていれば対処します。`設定を確認` と表示されたら、指摘された値を直すと `撮影開始` を押せます。
4. 保存先フォルダ名、JPEG品質、電池残量と空き容量の下限、テーマを変えるには、右上のスライダーのアイコンから `詳細設定` を開きます。
5. `撮影開始` を押し、予定を確認して `開始` を押します。初期設定では開始直後に1枚目、30分後に31枚目を撮る予定です。

| 撮影間隔 | 終了条件 | 詳細設定 |
| :---: | :---: | :---: |
| ![数値入力や増減ボタン、候補から10秒間隔に設定する画面](docs/screenshots/ja/interval.png) | ![終了条件に枚数を選び、300枚で約600 MBと表示された画面](docs/screenshots/ja/end-condition.png) | ![保存先フォルダ名、JPEG品質、電池残量と空き容量の下限、テーマの設定](docs/screenshots/ja/settings.png) |

### 試し撮りの撮影条件を固定する

`露出`、`ピント`、`ホワイトバランス` のうち、固定したい項目にチェックを入れます。本撮影の1枚目から、画面に表示された写真の設定を使います。一時停止からの再開時やカメラを開き直したときも同じ設定が続きます。チェックを入れなかった項目は自動調整のままです。たとえば日の出を撮るときは、ピントとホワイトバランスを固定し、露出だけを明るさに合わせて変えられます。

<img src="docs/screenshots/ja/test-shot.png" width="420" alt="Pixel 9の試し撮りでピントとホワイトバランスを固定し、露出を自動のままにした例">

`撮り直す` を押すと、自動設定でもう一度撮影し、チェックがすべて外れます。`完了` で選択を反映し、戻る操作では前の選択を維持します。固定をすべて解除するときは、もう一度試し撮りをして、何も選ばずに `完了` を押します。固定した項目は準備画面と開始前の確認画面に表示されます。次のセッションには引き継ぎません。

カメラから設定値を取得できない項目や、端末がその値を再設定できない項目は選べません。固定しても、端末の画像処理によって写真の見え方が変わることがあります。

### 画面と電力

撮影前に `画面と電力` を押して選びます。次の撮影にも選んだモードを引き継ぎます。

<img src="docs/screenshots/ja/screen-power.png" width="300" alt="3つのモードとそれぞれの使い方がわかる「画面と電力」の設定画面">

| モード | 動作 |
| --- | --- |
| 黒画面で点灯を維持（初期設定） | 画面を暗くしたまま点灯を維持し、撮影間隔を安定させます。電源ボタンで消灯すると撮影が遅れることがあります。 |
| 消灯時の遅れを抑える | 端末の設定に従って消灯します。1分以上の間隔では、端末が許可していれば正確なアラームで撮影ごとに端末を起こします。電池消費が増えることがあります。 |
| 電池の持ちを優先 | 端末の設定に従って消灯します。節電のためにAndroidが複数の処理をまとめて端末を起こすので、撮影が遅れることがあります。 |

1分未満の間隔では、どのモードでも撮影の合間はカメラを起動したままにします。変わるのは画面の動作だけです。旧版で `撮影中は画面を暗くする` をオフにしていた場合は、同じ動作の `電池の持ちを優先` に引き継ぎます。

### 撮影中と撮影後の操作

黒画面をタップすると進み具合がわかります。1.5秒長押しし、確認画面で黒画面を閉じても撮影は続きます。どのモードでも、撮影中に `画面を暗くする` を押すと、選んだモードのまま黒画面にできます。

撮影中は最新の画像、次の撮影までの残り時間、保存枚数、失敗の有無がわかります。一時停止と再開は、撮影中の画面からも通知からも操作できます。途中で撮影を終えるときは `終了` を押し、確認画面で `停止` を押します。

撮影中の `画像` または準備画面の `前回の撮影` から画像一覧を開けます。サムネイルをタップすると画像が開きます。共有や削除をするには `選択` を押すか、画像を長押しします。さらに前の画像は `他の撮影` から開けます。

撮影の完了、エラーによる停止、端末の再起動による中断は通知でお知らせします。端末を再起動した後は、アプリを開いて `再開` を押すと、未完了の撮影を続けられます。

### 撮影終了条件を選ぶ

| 撮影終了条件 | 設定方法 |
| --- | --- |
| 期間 | 秒・分・時間・日を単位に整数で入力するか、30分（初期値）・1時間・1日・1週間・30日・365日から選びます。 |
| 日時 | 終了する日付と時刻を分単位で入力するか、カレンダーと時計から選びます。 |
| 枚数 | 保存したい枚数を入力するか、100枚・300枚・600枚・1000枚から選びます。 |
| 手動 | 撮影のペースを確認し、空き容量に注意します。撮影を終えるときは撮影中の画面で `終了` を押します。 |

最初の1枚は開始時刻に撮影します。期間や終了日時を指定し、終了時刻が撮影予定と重なる場合は、その回も含みます。たとえば10秒間隔で5分間なら、予定は31枚です。

`枚数` では、今回の撮影で保存に成功した枚数を数えます。保存先にあった画像は含まず、撮影済みの画像を削除しても枚数は減りません。10秒間隔で31枚なら最短で5分です。一時停止や撮影の見送り、失敗があると、元の撮影間隔を保ったまま目標に達するまで続けるため、終了が遅れます。

空き容量が下限を下回ると撮影を停止します。`枚数` と `手動` では、撮影や保存の失敗が続くと一時停止することがあります。

画像の保存後、枚数を記録する前にアプリが中断すると、フォルダ内の画像が目標より多くなることがあります。最後の1枚で中断した場合は、一時停止して画像の確認を促します。足りない場合だけ再開してください。

### 秒単位で撮影する

撮影間隔の単位に `秒` を選び、1〜59を入力します。開始・終了日時は分単位で指定します。撮影の合間もカメラを開いたままにするため、[自動調整の安定](#カメラを開いてから撮影するまで)を待つのは初回とカメラを開き直したときだけです。

カメラの準備や撮影、保存が次の予定時刻までに終わらない場合は、その回を飛ばし、以降は元の予定に沿って撮影します。このように飛ばした回は「失敗・見送り」の件数に含まれず、CSVにも個別の記録は残りません。

**1秒間隔**を選ぶと、撮影開始前の確認画面に、端末の発熱や撮影の抜けに関する注意書きが表示されます。

画面を消すと撮影が遅れる場合があるため、画面を点灯したまま輝度を下げる黒画面表示をおすすめします。カメラの接続を維持するため、発熱や電池消費が増えることがあります。10秒間隔で1時間撮影すると最大361枚で、JPEGが1枚2 MBなら約722 MBです。実際の容量は画像によって変わります。

### カメラを開いてから撮影するまで

撮影間隔が1分以上の場合、画面が点灯している間は、黒画面モードを含めてアプリ内のタイマーで撮影時刻を管理します。予定の最大6秒前にカメラを開いて準備し、保存後に閉じます。準備中にカメラの使用を示すマークが出ることがありますが、撮影は予定時刻まで待ちます。`今すぐ` の場合、1枚目の準備は `開始` を押した時点で始まります。

画面が完全に消灯すると、準備開始時に端末を起こすアラームを1件設定します。準備から保存までCPUのスリープを抑え、撮影の合間はスリープできるようにします。正確なアラームを使えない場合は、起床時刻に幅のあるアラームを使います。警告が表示されたら、バッテリー最適化の設定を確認してください。深いスリープ中は正確なアラームもAndroidの制限を受けます。カメラの起動や保存に時間がかかると、撮影が遅れることもあります。

試し撮りを含め、カメラを開くたびに、初期化の後で固定していない項目の自動調整が安定するまで最大5秒待ちます。端末から取得できる情報をもとに、調整中の項目がない状態が5フレーム続いたら撮影します。5秒経っても安定を確認できない場合は、そのまま撮影を試みます。

## 保存先

JPEG画像は撮影ごとに共有ストレージのフォルダに保存され、ファイル管理アプリからも開けます。

```text
Pictures/LongIntervalCamera/{session_id}/yyyyMMdd_HHmmss_SSS.jpg
```

フォルダ名の初期値は `session_20260505_120000` のように開始日時で決まります。名前を指定する場合は撮影前に `詳細設定` を開きます。

撮影中の画面または画像一覧で `ログ` を押すと、その撮影の記録を確認できます。`capture_log.csv` は画像と同じフォルダかアプリの管理領域に保存されます。`失敗・見送りのみ` を選んでいても、`CSVを共有` では全件を `{session_id}_capture_log.csv` として共有します。

撮影の遅れを調べるには、予定時刻の `scheduled_time` と `actual_time` を比較します。撮影に成功した行の `actual_time` は、アプリがカメラに撮影を依頼する直前の時刻です。シャッターが切れた時刻や保存完了時刻とは異なります。

## 注意

- 端末の省電力設定やDozeにより、撮影時刻が遅れる場合があります。
- 長時間運用では充電しながら使うことを推奨します。
- 安定運用のため、必要に応じてバッテリー最適化から除外してください。
- 本アプリは動画生成を行いません。タイムラプス動画化はPC等の外部ツールで行ってください。

## 開発者向け

### ビルド

アプリはKotlin、AndroidのView、CameraXを使っています。撮影時刻の計算、保存先、エラー処理の詳細は[仕様書](docs/LongIntervalCamera_spec.md)を参照してください。

JDK 17とAndroid SDK Platform 36を用意して、debug APKをビルドします。

```powershell
.\gradlew.bat :app:assembleDebug
```

単体テストとlintも実行するには、次のコマンドを使います。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --no-daemon
```

debug APKは次の場所に生成されます。

```text
app/build/outputs/apk/debug/app-debug.apk
```

ローカルで署名済みのrelease APKを作るには、ビルド前に環境変数 `RELEASE_KEYSTORE_PATH`、`RELEASE_KEYSTORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD` を設定します。

```powershell
.\gradlew.bat :app:assembleRelease
```

release APKは次の場所に生成されます。

```text
app/build/outputs/apk/release/app-release.apk
```

公開用の `applicationId` は `com.shiromatz.longintervalcamera` です。

### ローカルビルドしたAPKをインストール

USBデバッグを有効にした端末を接続し、ADBでインストールします。

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

接続中の端末は次のコマンドで確認できます。

```powershell
adb devices -l
```

### リリース

`v*` タグをpushすると、[GitHub Actions](.github/workflows/android-apk.yml) が署名済みAPKをビルドし、GitHub Releasesに公開します。

事前にGitHub repository secretsへ以下を登録してください。

```text
RELEASE_KEYSTORE_BASE64
RELEASE_KEYSTORE_PASSWORD
RELEASE_KEY_ALIAS
RELEASE_KEY_PASSWORD
```

`RELEASE_KEYSTORE_BASE64` はrelease keystoreをBase64化した値です。PowerShellでは次のコマンドで新しい鍵を作成できます。既存アプリの更新には、これまでと同じ署名鍵を使ってください。

```powershell
New-Item -ItemType Directory -Force .release
keytool -genkeypair -v -keystore .release\longintervalcamera-release.jks -alias longintervalcamera -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=LongIntervalCamera, O=shiromatz, C=JP"
```

`keytool` はJDKまたはAndroid Studioに含まれます。`RELEASE_KEY_ALIAS` には `longintervalcamera` を設定します。`RELEASE_KEYSTORE_PASSWORD` と `RELEASE_KEY_PASSWORD` には、keystore作成時に入力したパスワードを設定します。

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes(".release\longintervalcamera-release.jks"))
```

タグをpushすると、GitHub Releaseに `LongIntervalCamera-release.apk` と `LongIntervalCamera-release.apk.sha256` が添付されます。下の例のタグ名は、リリース対象の未使用のバージョンに置き換えてください。

```powershell
git tag v1.0.1
git push origin v1.0.1
```

## ドキュメントとローカル開発のCI/CD

`main` へのpushとプルリクエストでは、変更が次の範囲に収まる場合に限り、[パスの判定処理](scripts/ci-impact.mjs)によりAndroidビルドを省略します。

- `docs/` と `notes/` 配下の `.md` と `.txt`、リポジトリ直下の `AGENTS.md`、`PLANS.md`、`README.md`
- `.vscode/` 配下の `settings.json`、`extensions.json`、`launch.json`、`tasks.json`
- `.devcontainer/`、`local-dev/`、`scripts/local-dev/` 配下のファイル

ローカル開発用のディレクトリは手動作業専用です。アプリ本体、ビルドスクリプト、CIからは読み込まないでください。

`README.ja.md` やスクリーンショットなど、上記以外のファイルを変更すると通常のビルドが走ります。Gitで変更前後を比較できない場合、手動実行時、リリースタグのpush時も同様です。パスの判定処理は `node --test scripts/ci-impact.node-test.mjs` でテストできます。

## ライセンス

このプロジェクトはMIT Licenseで公開しています。詳細は [LICENSE](LICENSE) を参照してください。

画面例に使った花の写真は、Wikimedia CommonsにあるAjith Samuel氏の動画 [*Opening up to the world... a macro time lapse.*](https://commons.wikimedia.org/wiki/File:Time-lapse_of_a_flower_blooming.webm)（[CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)）から切り出したものです。プレビューとサムネイルでは、アプリが表示枠に合わせて画像をトリミングしています。

アプリに含む書体 [Zen Maru Gothic](https://github.com/googlefonts/zen-marugothic) と [Saira](https://github.com/Omnibus-Type/Saira) は SIL Open Font License 1.1 で配布されています。ライセンス文は [app/src/main/assets/licenses](app/src/main/assets/licenses) にあります。Zen Maru Gothic は、よく使う文字に絞り、数字と漢字が行の中央に来るよう縦位置を調整した版です。作り直すときは [scripts/subset-fonts.py](scripts/subset-fonts.py) を使います。
