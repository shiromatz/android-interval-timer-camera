# LongIntervalCamera

[English](README.md) | 日本語

Androidスマートフォンを長期観測用のインターバル静止画カメラとして使うための個人向けアプリです。

APKを端末に直接インストールして使います。指定した間隔でアウトカメラを使って撮影し、JPEG画像とCSVログをセッションごとに保存します。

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
- 今すぐ、または指定した日時に撮影を開始し、期間・終了日時・保存枚数・手動のいずれかで終了
- 秒・分・時間・日単位のインターバル設定
- セッションごとの保存フォルダ作成
- 撮影成功、失敗、スキップ結果のCSVログ保存
- Foreground Serviceと通知による長時間撮影
- 一時停止、再開、停止
- 撮影中に画面を暗くする黒画面表示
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

1. アプリを起動し、`試し撮り` で写り方と1枚の容量を確かめます。試し撮りの画像は保存されません。
2. 画面上部の文（初期値は「今すぐ / 1分 ごとに / 30分 のあいだ撮る」）の値を押し、開始、撮影間隔、終了を変えます。値を押すと下に入力欄が開き、`決定` で閉じます。数字は直接入力でき、全角数字も使えます。日時はカレンダーと時計からも選べます。
3. 文の下に、枚数と必要容量の目安、終わる時刻が表示されます。設定に誤りがあると `設定を確認` と理由が表示され、`撮影開始` は押せません。
4. `端末の準備ができています` の代わりに警告が出ていれば対応します。
5. 保存先フォルダ名、JPEG品質、電池残量と空き容量の下限、テーマを変える場合は、右上のボタンから `詳細設定` を開きます。
6. `撮影開始` を押します。
7. 撮影中の画面では、最新の画像、次の撮影までの時間、撮影済みの枚数、終わる時刻、失敗した撮影を確認できます。通知からも状態の確認、一時停止、再開ができます。
8. 画面表示を抑えたい場合は `画面を暗くする` を押します。`撮影中は画面を暗くする` をオンにしておくと、撮影開始と同時に暗くなります。元に戻すには画面を長押しします。

撮影中の `画像` または準備画面の `前回の撮影` を押すと、画像が新しい順に並びます。タップすると画像を開きます。共有や削除をするには `選択` を押すか、画像を長押しして選びます。以前の撮影は `他の撮影` から開けます。

撮影の完了、エラーによる停止、端末の再起動による中断は、通知でお知らせします。

試し撮りを含め、カメラを開くたびに、初期化の後で自動露出・オートフォーカス・ホワイトバランスが安定するまで最大5秒待ちます。端末から取得できる情報をもとに、調整中の項目がない状態が5フレーム続いたら撮影します。5秒経っても安定を確認できない場合は、そのまま撮影を試みます。

### 撮影終了条件を選ぶ

| 撮影終了条件 | 設定方法 |
| --- | --- |
| 期間 | 秒・分・時間・日を単位に整数で入力するか、30分（初期値）・1時間・1日・1週間・30日・365日から選びます。 |
| 日時 | 終了する日付と時刻を分単位で入力するか、カレンダーと時計から選びます。 |
| 枚数 | 保存したい枚数を入力するか、100枚・300枚・600枚・1000枚から選びます。 |
| 手動 | 1時間あたりの枚数と必要容量の目安を確認します。撮影を終えるときは撮影中の画面で `終了` を押します。 |

最初の1枚は開始時刻に撮影します。期間や終了日時を指定し、終了時刻が撮影予定と重なる場合は、その回も含みます。たとえば10秒間隔で5分間なら、予定は31枚です。

`枚数` では、今回の撮影で保存に成功した枚数を数えます。保存先にあった画像は含まず、撮影済みの画像を削除しても枚数は減りません。10秒間隔で31枚なら最短で5分です。一時停止や撮影の見送り、失敗があると、元の撮影間隔を保ったまま目標に達するまで続けるため、終了が遅れます。

空き容量が下限を下回ると撮影を停止します。`枚数` と `手動` では、撮影や保存の失敗が続くと一時停止することがあります。

画像の保存後、枚数を記録する前にアプリが中断すると、フォルダ内の画像が目標より多くなることがあります。最後の1枚で中断した場合は、一時停止して画像の確認を促します。足りない場合だけ再開してください。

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

アプリに含む書体 [Zen Maru Gothic](https://github.com/googlefonts/zen-marugothic) と [Saira](https://github.com/Omnibus-Type/Saira) は SIL Open Font License 1.1 で配布されています。ライセンス文は [app/src/main/assets/licenses](app/src/main/assets/licenses) にあります。Zen Maru Gothic は、よく使う文字に絞り、数字と漢字が行の中央に来るよう縦位置を調整した版です。作り直すときは [scripts/subset-fonts.py](scripts/subset-fonts.py) を使います。
