# LongIntervalCamera

[English](README.md) | 日本語

Androidスマートフォンを長期観測用のインターバル静止画カメラとして使うための個人向けアプリです。

Google Play配布ではなく、手元の端末へAPKを直接インストールして使うことを前提にしています。指定した開始日時から終了日時まで、指定間隔でアウトカメラ撮影を行い、JPEG画像とCSVログをセッション単位で保存します。

## すぐ試す

1. [GitHub Releases](https://github.com/shiromatz/android-interval-timer-camera/releases/latest) を開きます。
2. 最新リリースの `LongIntervalCamera-release.apk` をAndroid端末へダウンロードします。
3. ダウンロードしたAPKを開いてインストールします。
4. 端末で提供元不明アプリの許可を求められた場合は、このAPKのインストールを許可します。

PCにダウンロードしてADBでインストールする場合:

```powershell
adb install -r LongIntervalCamera-release.apk
```

## 主な機能

- アウトカメラのみを使ったJPEG撮影
- 開始日時、終了日時、撮影間隔の指定
- 秒・分・時間単位のインターバル設定
- セッションごとの保存フォルダ作成
- 撮影成功、失敗、スキップ結果のCSVログ保存
- Foreground Serviceと通知による長時間撮影
- 一時停止、再開、停止
- 画面暗転モード
- 端末再起動後の未完了セッション検出
- 試し撮りによる構図と画像サイズの確認
- 保存済み画像のサムネイル一覧、共有、削除
- 撮影ログの表示、失敗・見送りの絞り込み、CSVの共有
- ライト・ダークテーマ（初期値は端末の設定に合わせる）
- 日本語表示（端末の言語が日本語の場合）と英語表示（その他の言語）

## 対象環境

- Android 8.0以上
- アウトカメラ搭載端末

開発と動作確認はPixel 6aを主対象にしています。

## 使い方

1. アプリを起動し、`試し撮りで構図を確認` で写り方を確かめます。試し撮りの画像は保存されません。
2. 開始（`今すぐ` または `日時を指定`）、撮影間隔、撮影期間を選びます。推定枚数と必要容量がその場で表示されます。
3. `端末の確認` に警告があれば対応します。
4. 保存先フォルダ名、JPEG品質、バッテリー下限、空き容量下限、テーマを変える場合は `詳細設定を表示` を押します。
5. `撮影開始` を押します。
6. 撮影中の画面では、次回撮影までの時間、進み具合、失敗・見送りの回数、最新の画像を確認できます。通知からも状態の確認、一時停止、再開ができます。
7. 画面表示を抑えたい場合は黒画面表示を使います。閉じるには画面を長押しします。

`画像` を押すと、画像が新しい順に並びます。タップすると画像を開きます。共有や削除をするには `選択` を押すか、画像を長押しして選びます。以前の撮影は `他の撮影` から開けます。

撮影の完了、エラーによる停止、端末の再起動による中断は、通知でお知らせします。

試し撮りを含め、カメラを開くたびに、初期化の後で自動露出・オートフォーカス・ホワイトバランスが安定するまで最大5秒待ちます。端末から取得できる情報をもとに、調整中の項目がない状態が5フレーム続いたら撮影します。5秒経っても安定を確認できない場合は、そのまま撮影を試みます。

### 秒単位で撮影する

撮影間隔の単位に `秒` を選び、1〜59を入力します。開始・終了日時は従来どおり分単位です。撮影の合間もカメラを開いたままにするため、安定を待つのは初回とカメラを開き直したときだけです。

カメラの準備や撮影、保存が次の予定時刻までに終わらない場合は、その回を飛ばし、以降は元の予定に沿って撮影します。このように飛ばした回は「失敗・見送り」の件数に含まれず、CSVにも個別の記録は残りません。

**1秒間隔**を選ぶと、撮影開始前の確認画面に、端末の発熱や撮影の抜けに関する注意書きが表示されます。

画面を消すと撮影が遅れる場合があるため、画面を点灯したまま輝度を下げる黒画面表示をおすすめします。カメラの接続を維持するため、発熱や電池消費が増えることがあります。10秒間隔で1時間撮影すると最大361枚で、JPEGが1枚2 MBなら約722 MBです。実際の容量は画像によって変わります。

## 保存先

撮影画像は共有Pictures配下に保存します。

```text
Pictures/LongIntervalCamera/{session_id}/
```

各セッションフォルダにはJPEG画像が保存されます。Google Filesなどのファイル管理アプリからも参照できます。CSVログはアプリ内の `ログ表示` から確認でき、`CSVを共有` で他のアプリへ渡せます。

画像ファイル名:

```text
yyyyMMdd_HHmmss_SSS.jpg
```

ログファイル:

```text
capture_log.csv
```

撮影時の `actual_time` には、アプリがカメラに撮影を依頼する直前の時刻を記録します。シャッター時刻や保存完了時刻とは異なります。

## 注意

- 端末の省電力設定やDozeにより、撮影時刻が遅れる場合があります。
- 長時間運用では充電しながら使うことを推奨します。
- 安定運用のため、必要に応じてバッテリー最適化から除外してください。
- 本アプリは動画生成を行いません。タイムラプス動画化はPC等の外部ツールで行ってください。

## 開発者向け

### ビルド

開発環境ではKotlin、Android Gradle Plugin、CameraXを使用します。

Android SDKが利用できる環境でdebug APKを生成します。

```powershell
.\gradlew.bat :app:assembleDebug
```

テストとlintを含めて確認する場合:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --no-daemon
```

生成されるdebug APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

公開配布用のrelease APKは、release署名用の環境変数を設定した状態で生成します。

```powershell
.\gradlew.bat :app:assembleRelease
```

生成されるrelease APK:

```text
app/build/outputs/apk/release/app-release.apk
```

公開用の `applicationId` は `com.shiromatz.longintervalcamera` です。

### ローカルビルドしたAPKをインストール

USBデバッグを有効にした端末を接続し、ADBでインストールします。

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

端末が認識されているか確認する場合:

```powershell
adb devices -l
```

### リリース

GitHub Releases向けの署名済みAPKは、`v*` タグをpushするとGitHub Actionsで自動生成されます。

事前にGitHub repository secretsへ以下を登録してください。

```text
RELEASE_KEYSTORE_BASE64
RELEASE_KEYSTORE_PASSWORD
RELEASE_KEY_ALIAS
RELEASE_KEY_PASSWORD
```

`RELEASE_KEYSTORE_BASE64` はrelease keystoreをBase64化した値です。PowerShellでは以下で作成できます。

```powershell
New-Item -ItemType Directory -Force .release
keytool -genkeypair -v -keystore .release\longintervalcamera-release.jks -alias longintervalcamera -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=LongIntervalCamera, O=shiromatz, C=JP"
```

`keytool` はJDKまたはAndroid Studioに含まれます。`RELEASE_KEY_ALIAS` には `longintervalcamera` を設定します。`RELEASE_KEYSTORE_PASSWORD` と `RELEASE_KEY_PASSWORD` には、keystore作成時に入力したパスワードを設定します。

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes(".release\longintervalcamera-release.jks"))
```

タグをpushすると、GitHub Releaseに `LongIntervalCamera-release.apk` と `LongIntervalCamera-release.apk.sha256` が添付されます。

```powershell
git tag v1.0.1
git push origin v1.0.1
```

## ライセンス

このプロジェクトはMIT Licenseで公開しています。詳細は [LICENSE](LICENSE) を参照してください。
