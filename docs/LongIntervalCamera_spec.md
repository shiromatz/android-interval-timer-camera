# LongIntervalCamera 仕様書

対象は [v1.5.0](https://github.com/shiromatz/android-interval-timer-camera/releases/tag/v1.5.0) です。操作手順と画面例は [日本語版README](../README.ja.md#使い方) と [English README](../README.md#usage) に掲載しています。

## 1. 目的

Androidスマートフォンを定点観測に使い、花の開花のような短時間の変化から数か月にわたる変化まで、背面カメラで記録する。撮影結果はJPEG画像とCSVログとして端末に保存する。

---

## 2. 対象環境

### 2.1 開発環境

- Kotlin、Gradle Kotlin DSL、JVM 17
- `compileSdk` と `targetSdk` は36、`minSdk` は26
- UIはAndroidのViewをKotlinで組み立てる
- 撮影にはCameraX 1.6.0を使う

ビルド設定は [app/build.gradle.kts](../app/build.gradle.kts)、依存ライブラリのバージョンは [libs.versions.toml](../gradle/libs.versions.toml) を参照。

### 2.2 実行環境

Android 8.0以上で背面カメラを備えた端末に、[GitHub Releases](https://github.com/shiromatz/android-interval-timer-camera/releases/latest) の署名済みAPKを直接インストールする。長時間の撮影では充電しながらの使用を推奨する。

---

## 3. 基本要件

- 開始は即時または指定日時、間隔は最短1秒。終了条件は期間・日時・枚数・手動の4種類。30日間、1時間おきの撮影にも対応する。
- 撮影前に試し撮りで構図と画像サイズを確認できる。設定に合わせて枚数、必要容量、終了時刻の目安を表示する。
- 撮影中は常駐通知から一時停止・再開できる。黒画面で輝度を抑えられる。
- セッションごとにJPEG画像とCSVログを保存する。画像の閲覧・共有・削除、ログの絞り込み・共有に対応する。
- セッションの設定と進捗を端末に保存し、端末再起動後は未完了の撮影を検出する。

---

## 4. 対象外

- Google Play公開対応
- 広告
- 課金
- ユーザーアカウント
- クラウドアップロード
- 動画生成
- インカメラ撮影
- 複数カメラ選択
- AI解析
- 顔認識
- モーション検知
- Web管理画面
- 遠隔操作
- バックグラウンドでユーザーに見えない隠し撮影

---

## 5. Androidの制約と設計

### 5.1 フォアグラウンドサービス

ユーザーが開始した撮影をカメラ用のフォアグラウンドサービスで実行し、待機中や撮影中の状態を通知に表示する。

### 5.2 Dozeへの対応

省電力機能により、画面消灯中などは撮影が遅れる場合がある。

- 1分以上の間隔では、黒画面を含む点灯中はフォアグラウンドサービス内のタイマーで待つ。完全消灯中は準備開始時刻に端末を起こすため、`AlarmManager` のアラームを1件併用する。種類は「画面と電力」の選択と端末の許可状態で決める（18.1節）。再点灯時と準備開始時にアラームを取り消す。消灯中の精度は保証しない。
- 1分未満では、フォアグラウンドサービス内で次の撮影まで待つ。完全消灯中の間隔精度は保証しない。

### 5.3 端末再起動時の扱い

[BootReceiver](../app/src/main/kotlin/com/example/longintervalcamera/scheduler/BootReceiver.kt) は起動完了時に未完了のセッションを一時停止にし、中断を通知する。端末の再起動だけでカメラを起動することはない。

`再開` を押すと、元の撮影予定に沿って現在時刻より後の最初の回から再開する。すでに目標枚数に達した場合や期限内の予定が残っていない場合は完了する。最終画像の保存が未確認の場合は、画像を確認してから再開を判断する。

---

## 6. アプリ名と識別子

| 項目 | 値 |
| --- | --- |
| アプリ名 | LongIntervalCamera |
| 公開APKの `applicationId` | `com.shiromatz.longintervalcamera` |
| ソースコードの `namespace` | `com.example.longintervalcamera` |

---

## 7. 画面仕様

### 7.1 メイン画面

セッションの状態に応じて、準備画面と撮影中画面を切り替える。

#### 準備画面（未設定・完了・停止・エラー停止）

上部の設定領域に、設定を1つの文として表示する。初期設定は「今すぐ、1分ごとに、30分のあいだ撮る」。値を押すと、下の領域がその値の入力欄に替わり、`決定` で戻る。

- 開始は `今すぐ` または `日時を指定`（分単位）。
- 撮影間隔
  - 秒・分・時間・日から選択する。初期値は1分。
  - 10秒・1分・30分・1時間・1日のボタンを置く。
  - 秒の範囲はrelease APK、debug APKともに1〜59とする。
- 撮影終了条件は期間・日時・枚数・手動の4つから1つを選択し、選択した条件の入力欄だけを表示する。
  - 期間は正の整数と秒・分・時間・日の組み合わせ。30分（初期値）・1時間・1日・1週間・30日・365日のボタンを置く。1日は24時間とする。
  - 日時は日付と時刻を分単位で入力する。カレンダーと24時間表示の時計からも選べる。
  - 枚数は保存目標を正の整数で指定する。増減ボタンは10枚単位とし、100・300・600・1000枚のボタンを置く。
  - 手動では自動終了しない旨と空き容量への注意を表示する。次の新規セッションでは手動を引き継がず、期間の30分に戻す。
- 数値は直接入力でき、全角数字も受け付ける。年は現在と異なる場合だけ表示する。
- 文の下に、枚数と必要容量の目安、終わる時刻（枚数指定では最短の時刻）を表示する。手動では撮影のペースを表示する（第20節）。必要容量が空き容量を超える場合は警告する。
- 入力に誤りがある間は `設定を確認` と理由を表示し、`撮影開始` を押せなくする。
- 入力欄を開いていないときは、下の領域に次を並べる。
  - 試し撮り
  - `画面と電力` には選択中のモードを表示する。押すと3択になり、`決定` で戻る。初期値は `黒画面で点灯を維持`。開始確認時にもモードを表示する。
  - 開発版の `端末の状態` は電池残量・電源の接続状態・空き容量を表示する。欄全体はタップできず、右シェブロンも付けない。電源未接続や「電池の持ちを優先」での消灯時の遅れは案内として扱う。
  - 電池残量や空き容量が設定した下限を下回る場合、下限を残すと撮影予定の容量が足りない場合、正確なアラームを使えない場合（「消灯時の遅れを抑える」で1分以上の間隔）、バッテリー最適化の対象になっている場合は、該当する警告を併記する。
  - バッテリー最適化の対象になっている場合だけ、状態欄の下に独立した `省電力設定を開く` ボタンを表示する。設定から戻ると状態を再評価する。
  - `前回の撮影` には状態と枚数を表示する。エラーで停止した場合は理由と対処も表示する。押すと画像一覧を開く。
- 右上のボタンから詳細設定画面を開く。
  - 保存先フォルダ名（空欄なら開始日時）
  - JPEG品質（1〜100、初期値は90）
  - `電池が少ないとき` で設定した残量を下回る間は撮影を見送る（初期値は10%）
  - `空き容量が少ないとき` で設定した容量を下回ったら撮影を停止する（初期値は1 GB）
  - テーマ（端末に合わせる・ライト・ダーク。初期値は端末に合わせる）
  - 省電力設定を開く

解像度はCameraXの選択に従う。画面の回転やテーマの変更で入力内容を失わない。

v1.4.1ではステータスバーの背景をスクロール領域の外に置く。キーボードを開いて設定欄をスクロールしても、端末の時計や通知アイコンに入力内容が重ならない。

#### 撮影中画面（待機中・撮影中・一時停止中）

テーマによらず黒地とする。

- 上部に最新の画像（タップで開く）を大きく表示し、充電状態と空き容量、撮影時刻を重ねる。まだ画像がない場合はその旨を表示する。
- 次回撮影までの残り時間を、60目盛りのリングと予定時刻で表示する。一時停止中は状態を表示する。
- 撮影済み枚数 / 推定枚数、終了予定。枚数指定では残り枚数と次回予定から最短の終了見込みを更新し、一時停止中は残り枚数を表示する。手動では止めるまで続く旨を表示する。
- 失敗・見送りがあれば、最後に失敗した時刻または回数を表示する。失敗の理由と対処、一時停止の理由、バッテリー最適化の警告も表示する。
- 一時停止、画像、ログ、終了（確認あり）。一時停止中は `画面を暗くする` の代わりに `再開` を表示する。

### 7.2 試し撮り

- セッションと同じカメラ処理とJPEG品質で1枚撮影し、画面に表示する
- 表示中の写真から露出・ピント・ホワイトバランスを個別に選び、完了で今回のセッションに反映する。選ばなかった項目は自動調整とする。準備画面と開始前の確認画面に固定項目を表示する
- 撮り直しは自動設定で行い、チェックを外す。戻る操作や撮影失敗時は確定済みの選択を変更しない。端末が手動設定に対応していない項目や静止画の撮影結果から値が得られない項目は選べない
- 画像は保存しない。表示後に一時ファイルを削除する
- 同じJPEG品質の間は、そのファイルサイズを必要容量の計算に使う
- 撮影中のセッションがある間は使えない

### 7.3 画像一覧

- 新しい順に3列のサムネイルで表示し、タップで画像を開く
- 共有と削除は、選択した画像だけを対象にする。削除前に確認する
- 以前のセッションの画像とログも開ける

### 7.4 ログ画面

- 新しい順に表示し、失敗・見送りだけに絞り込める
- `CSVを共有` は絞り込みにかかわらず、セッション全体のログを共有する

### 7.5 表示言語と見た目

- 端末の言語が日本語の場合は日本語、それ以外は英語で表示する
- 英語表示での撮影結果は、`SUCCESS` などログの値をそのまま表示する。CSVの値は言語によらず変えない
- テーマはアプリ内で選べる。初期値では端末の設定に従う。黒画面はテーマによらず黒とする
- 端末の文字サイズの設定に従う。設定の文の値など大きな文字は、拡大の幅を抑え、長い値は1行に収まるよう縮める
- 書体はZen Maru Gothic（準備画面、詳細設定、画像一覧、ログ）と、撮影中画面の数字にSaira Semi Condensedを使う。どちらもアプリに含める

---

## 8. 黒画面仕様

### 8.1 BlackoutActivity

黒画面専用のActivityを使い、撮影を続けたまま画面の明るさを抑える。

- 背景は完全な黒
- 画面上には最小限の状態表示のみ
  - 現在の状態だけを暗く小さく表示する。焼き付き防止のため位置を1分ごとにずらす
  - タップまたは戻る操作で、状態の詳細と閉じ方を8秒間表示する
- 画面輝度を最低にする
- 黒画面を閉じるには1.5秒長押ししてから確認する。撮影は継続する。戻る操作では閉じない

- 黒画面表示中は画面の点灯を維持する。どのモードでも撮影中に黒画面を開閉できる。手動で開閉しても、消灯時の動作や次回の設定は変えない。
- 端末の省電力設定によっては停止する可能性があるため、初回起動時にバッテリー最適化除外を案内する

---

## 9. 撮影仕様

### 9.1 カメラ

[CameraCaptureManager](../app/src/main/kotlin/com/example/longintervalcamera/camera/CameraCaptureManager.kt) はCameraXの `CameraSelector.DEFAULT_BACK_CAMERA` と `ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY` を使う。JPEG品質の初期値は90。

- [ManualControls](../app/src/main/kotlin/com/example/longintervalcamera/camera/ManualControls.kt) は試し撮りの静止画の撮影結果から、露光時間とISO感度、レンズの合焦位置、ホワイトバランスのゲインと色変換行列を取得する。選んだ項目だけ自動調整を切り、初回と再接続のたびに同じ背面カメラに値を設定する。
- 試し撮りを含め、カメラを接続するたびに [SettleTracker](../app/src/main/kotlin/com/example/longintervalcamera/camera/SettleTracker.kt) が固定していない項目の自動調整を確認する。端末が報告する項目に調整中のものがない状態が5フレーム続けば撮影に進む。状態を取得できない項目も許容する。
- 初期化後の待ち時間は最大5秒。安定を確認できずに期限を迎えても撮影を試みる。
- 未接続のときは予定の最大6秒前からカメラを開き、自動調整を始める。準備中も状態は `WAITING` とし、予定時刻まではファイルを作らず撮影も依頼しない。事前接続に失敗したら予定時刻に通常の初期化を試みる。
- 1分以上の間隔では1枚ごとに接続し、撮影後に解放する。1分未満では接続を再利用し、接続が続く限り安定待ちを繰り返さない。一時停止・終了時や電池不足による見送り時には解放する。

### 9.2 撮影処理

1. セッションが有効で、目標枚数に達していないことを確認する。
2. 期間・日時指定では、予定時刻が期限を過ぎた場合、または現在時刻が期限を撮影間隔より長く過ぎた場合に完了する。
3. 電池残量と空き容量を確認する。下限を下回った場合は第17節の処理を行う。
4. 事前に接続した背面カメラがあればそのまま使い、なければ初期化する。準備中に経過した時間も含めて自動調整の安定を最大5秒待つ。
5. 撮影を依頼する直前の時刻を取得し、JPEGファイル名を生成する。
6. `ImageCapture.takePicture()` で撮影し、保存結果を待つ。初期化を含む撮影処理が120秒で終わらない場合は撮影失敗とする。
7. 結果をログに記録し、保存に成功した場合だけ保存枚数を増やす。
8. 目標に到達したら完了する。続ける場合は元の撮影予定に沿って次回時刻を計算する。

---

## 10. ファイル保存仕様

### 10.1 保存先

共有ストレージのPictures配下に保存する。

```text
Pictures/LongIntervalCamera/{session_id}/
```

Android 10以降のscoped storageに対応するため、共有PicturesへのJPEG保存はMediaStore経由で行う。

### 10.2 ファイル名

ファイル名は以下の形式とする。

```text
yyyyMMdd_HHmmss_SSS.jpg
```

```text
20260505_140000_123.jpg
```

この形式により、ファイル名の辞書順ソートが撮影日時順と一致する。

### 10.3 セッションID

詳細設定の保存先フォルダ名をセッションIDに使う。前後の空白を取り除き、パス区切りなどに使われる文字を `_` に置き換える。空欄なら開始日時から `session_yyyyMMdd_HHmmss` 形式で生成する。

たとえば2026年5月5日12時に開始すると、既定のフォルダ名は `session_20260505_120000` となる。

---

## 11. 動画生成について

本アプリでは動画生成を行わない。

多数のJPEGファイルからタイムラプス動画を作成する処理は、PCや他のアプリで後処理する。

- JPEGファイルはセッション単位で1フォルダに保存する
- JPEGファイル名は `yyyyMMdd_HHmmss_SSS.jpg` 形式にする
- `capture_log.csv` に `scheduled_time`, `actual_time`, `file_path` を記録する

PCではJPEGが入ったフォルダで、たとえば次のように動画化できる。

```bash
printf "file '%s'\n" *.jpg > files.txt
ffmpeg -f concat -safe 0 -i files.txt -r 24 -c:v libx264 -pix_fmt yuv420p timelapse.mp4
```

---

## 12. ログ仕様

### 12.1 ログ形式

セッションごとに `capture_log.csv` に記録を追記する。撮影中の画面または画像一覧の `ログ` から確認できる。

- Android 10以降では、MediaStoreを通じてJPEGと同じフォルダへの保存を試みる。書き込めない場合はアプリ専用のDocuments領域に保存する。外部の専用領域が利用できなければ内部領域を使う。
- Android 9以前では、セッションフォルダ内のファイルに直接追記する。
- 共有領域とアプリ専用領域にログが分かれた場合は、両方を合わせて読み出す。`CSVを共有` では全件を `{session_id}_capture_log.csv` として渡す。

### 12.2 ログ項目

[CaptureLogger](../app/src/main/kotlin/com/example/longintervalcamera/logging/CaptureLogger.kt) が次の順序で9列を書き出す。

```text
session_id
scheduled_time
actual_time
result
file_path
battery_percent
free_space_bytes
error_type
error_message
```

`scheduled_time` は撮影予定時刻。撮影に成功した行の `actual_time` は、カメラの準備後、撮影を依頼する直前に取得した時刻で、JPEGファイル名にも使う。どちらもUTCオフセット付きの日時で記録する。シャッター時刻や保存完了時刻は記録しない。

### 12.3 result

| 種類 | CSVの値 |
| --- | --- |
| 保存成功 | `SUCCESS` |
| 電池残量・空き容量の不足 | `SKIPPED_LOW_BATTERY`、`SKIPPED_LOW_STORAGE` |
| カメラ初期化・撮影・保存の失敗 | `FAILED_CAMERA_INIT`、`FAILED_CAPTURE`、`FAILED_SAVE` |
| セッションの完了・手動停止・一時停止 | `SESSION_COMPLETED`、`SESSION_STOPPED_BY_USER`、`SESSION_PAUSED` |

`失敗・見送りのみ` の対象は電池残量・空き容量の不足と3種類の失敗。カメラの準備・撮影・保存中に過ぎた予定は個別に処理しないため、CSVの行も「失敗・見送り」の件数も増えない。

端末再起動による中断理由はセッション状態に保存する。`BootReceiver` はCSVに行を追加しない。

---

## 13. セッション状態管理

### 13.1 保存方式

[SessionRepository](../app/src/main/kotlin/com/example/longintervalcamera/data/SessionRepository.kt) は `SharedPreferences` に終了条件の種類を名前で保存する。期間・終了日時では絶対時刻、枚数では目標枚数、手動ではどちらも保存しない。旧版で種類が記録されていない場合は、保存済みの終了日時をそのまま期限にする。

### 13.2 セッション設定と進捗

[SessionConfig](../app/src/main/kotlin/com/example/longintervalcamera/data/SessionConfig.kt) に開始日時、撮影間隔、終了条件、保存先、JPEG品質、撮影条件の固定値、電池残量と空き容量の下限、画面と電力のモードを保持する。固定値は一時停止・再開をまたいで維持し、次のセッションには引き継がない。固定値のない旧版のセッションはすべて自動調整とする。進捗には次回予定、保存枚数、失敗・見送り件数、最終結果、連続失敗の回数や起点、最終画像の処理中を示す `pendingFinalShot` などを含む。

画面と電力は `screen_mode` に列挙名を保存し、次回にも引き継ぐ。予約中・撮影中・一時停止中の復元でもこの値を優先し、未設定または未知の値なら旧 `blackout` のオンを `DIM`、オフを `BATTERY` とする。旧版との互換性のため `blackout` も保存する。

[EndCondition](../app/src/main/kotlin/com/example/longintervalcamera/data/EndCondition.kt) は期間と日時を `Timed`、枚数を `Count`、手動を `Manual` で表す。`Timed` は期間から計算した期限か、直接指定した日時かを区別する。

### 13.3 SessionStatus

```kotlin
enum class SessionStatus {
    NOT_CONFIGURED,
    WAITING,
    RUNNING,
    PAUSED,
    COMPLETED,
    ERROR,
    STOPPED
}
```

---

## 14. スケジューリング仕様

### 14.1 基本方針

- 開始・終了日時は端末の日時を基準とする。秒単位の連続撮影では経過時間を基準に次回まで待機する。
- 秒単位の開始予約もサービス内で待機する。開始の1分前まではスリープを抑止しないため、完全消灯中は開始が遅れる場合がある。
- 1分以上の間隔では消灯・再点灯・時計変更・アラーム受信のたびに同じ待機処理が予定時刻までの残り時間を再計算する。アラームに渡す識別用の時刻は撮影予定時刻とし、準備開始時刻と区別する。アラーム受信時に別の撮影処理を並行して開始しない。
- 繰り返しアラームは使わない
- 予定時刻を永続化する
- アプリ再起動時に未完了セッションを検出する

### 14.2 次回撮影時刻

次回撮影時刻は、原則として前回の予定時刻に撮影間隔を足して求める。

```text
nextScheduledTime = previousScheduledTime + intervalMillis
```

撮影が遅れても元の予定を基準にする。たとえば1時間間隔の撮影で13時の回を13時7分に撮った場合、次の予定は14時となる。

### 14.3 遅延が大きい場合

処理中に過ぎた分をまとめて撮り直すことはしない。[SessionMath](../app/src/main/kotlin/com/example/longintervalcamera/util/SessionMath.kt) が、処理完了時点より後の最初の予定を求める。

- 1時間間隔で毎正時に撮るセッションを16時30分に再開すると、次の予定は17時となる。
- 10秒間隔で初回の撮影と保存に12秒かかれば、10秒後の回は飛ばし、次は20秒後となる。
- 1分未満の間隔で、待機から復帰した時点ですでに1間隔以上遅れているときも、その回を飛ばす。

---

## 15. 権限仕様

### 15.1 必須権限

[AndroidManifest.xml](../app/src/main/AndroidManifest.xml) に次の権限を宣言する。

```xml
<uses-permission android:name="android.permission.CAMERA" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_CAMERA" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.WAKE_LOCK" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
```

### 15.2 実行時権限

- 試し撮りではカメラ権限を確認し、未許可なら要求する。
- 撮影開始・再開時にはカメラ権限に加え、Android 13以降では通知権限も確認し、未許可なら要求する。
- 初回の省電力設定の案内は権限要求とは別に表示する。正確なアラームの権限は要求しない。

---

## 16. 通知仕様

常駐通知のタイトルにはアプリ名と状態を表示する。待機中・撮影中の本文には次回予定と保存枚数を表示し、一時停止中は進捗または一時停止の理由を表示する。

- 待機中・撮影中は `一時停止` を表示する。
- 一時停止中は `再開` を表示する。

通知のタップでアプリを開く。誤操作を防ぐため、停止は通知に置かない。

次の場合は、常駐通知とは別の通知で知らせる。

- 期間・終了日時・目標保存枚数による完了
- 連続失敗または最終画像の保存が未確認の場合の一時停止
- エラーによる停止（理由と対処を含む）
- 端末の再起動による中断

---

## 17. エラー処理

### 17.1 カメラ初期化失敗

`FAILED_CAMERA_INIT` を記録し、次の予定で再度初期化する。初期化に3回連続で失敗した場合は `ERROR` で停止する。

### 17.2 撮影失敗

- ログに `FAILED_CAPTURE` を記録
- 継続可能な場合は元の予定に沿って次回を予約する
- 失敗分を直後に取り戻さない

### 17.2.1 撮影中の終了と一時停止

- 撮影を依頼した後で終了または一時停止を押した場合、処理結果をログに記録し、保存に成功した画像を枚数に反映してから止める。
- 処理の完了を最大10秒待つ。保存成功で目標に達したら完了を優先し、次の撮影を予約しない。
- 枚数指定の最終撮影は依頼時に処理中の印を保存する。異常終了やタイムアウトで結果が不明のまま再開可能な場合は一時停止し、画像の確認を促す。自動で再撮影しない。

### 17.3 保存失敗

- ログに `FAILED_SAVE` を記録
- 空き容量を再確認する
- 空き容量不足ならセッションを停止する

### 17.4 バッテリー不足

- 最低バッテリー残量を下回った場合、撮影をスキップする
- ログに `SKIPPED_LOW_BATTERY` を記録
- 次回予定は通常どおり予約する

### 17.5 空き容量不足

- 最低空き容量を下回った場合、撮影をスキップする
- ログに `SKIPPED_LOW_STORAGE` を記録
- `ERROR` で停止する。

### 17.6 枚数・手動での連続失敗

撮影や保存が連続10回以上失敗し、最初の失敗から60秒以上経過したら一時停止して通知する。保存成功または一時停止からの再開で失敗の集計をリセットする。バッテリー不足による見送りは失敗回数に加えない。カメラ初期化失敗と空き容量不足による停止を優先する。

---

## 18. 省電力仕様

### 18.1 基本方針

- `黒画面で点灯を維持`（DIM）はアプリ画面から開始・再開すると黒画面を開く。電源ボタンなどで完全消灯した後は `電池の持ちを優先`（BATTERY）と同じく、起床に `setAndAllowWhileIdle` を使う。
- `消灯時の遅れを抑える`（TIMING）とBATTERYでは端末の設定に従って消灯する。1分以上の間隔でTIMINGを選んだときだけ、消灯中の起床に `setExactAndAllowWhileIdle` を使う。API 31以降は `canScheduleExactAlarms()` を確認する。利用不可なら準備画面で案内し、設定時の権限変更も含め `setAndAllowWhileIdle` に切り替える。
- 1分以上の間隔では、予約開始待ちや撮影間の長い待機中にCPUを起こし続けない。アラーム受信からサービスへの引き継ぎは上限10秒の部分Wake Lockで保護する。予定の最大6秒前から保存までカメラを開き、その間は撮影用の部分Wake Lockを保持する。
- 1分未満の間隔では、どのモードでも撮影の合間にカメラ接続とスリープ抑止を維持する。画面と電力の選択欄にこの旨を表示する。
- 1分未満の間隔では開始確認時に発熱や電池消費について案内する
- 1秒間隔の場合はさらに、撮影や保存が追いつかず一部の撮影を飛ばす可能性について注意を促す
- 撮影中は直近の保存画像を表示し、ライブプレビューは使わない
- 黒画面表示中は点灯を維持し、輝度を下げる
- 充電しながらの運用を推奨する

### 18.2 初回案内

初回起動時に `長時間運用の注意` を表示し、省電力機能で撮影が遅れたり止まったりする可能性を伝える。`省電力設定を開く` から端末の設定画面に移動できる。

---

## 19. 撮影開始と終了の確認

### 19.1 開始確認

`撮影開始` を押すと、`撮影セッションを開始します` と表示する。準備画面の設定文、枚数・容量の目安、終了見込みなどに加え、通知と省電力機能について案内する。枚数指定では失敗や見送りによる終了の遅れ、1分未満の間隔では第18節の注意を加える。

`今すぐ` の開始時刻は、確認画面で `開始` を押した時点で決まる。

### 19.2 終了確認

撮影中の画面で `終了` を押すと、`撮影セッションを停止しますか？` と表示する。`停止` を押すと撮影を終える。撮影済みの画像とログは残る。

---

## 20. 推定撮影枚数

期間・終了日時を指定した場合は開始日時、終了日時、間隔から推定枚数を計算する。

```text
estimatedCount = floor((endTime - startTime) / interval) + 1
```

開始時刻の1枚と、終了時刻にちょうど重なる予定を含める。以下は遅延や見送りがない場合の予定枚数で、保存に成功する枚数は端末の状態によって変わる。

| 撮影期間 | 間隔 | 予定枚数 |
| --- | --- | ---: |
| 30分（初期設定） | 1分 | 31枚 |
| 1時間 | 10秒 | 361枚 |
| 30日 | 1時間 | 721枚 |
| 2026年5月5日正午から6月5日正午までの31日間 | 1時間 | 745枚 |

枚数指定では初回が開始時刻なので、最短の所要時間は `(目標枚数 - 1) × 撮影間隔` となる。今回のセッションで保存に成功した累計を使い、既存ファイルや撮影後の削除は反映しない。失敗・見送り・一時停止で終了見込みは遅れる。撮れなかった分を続けて撮ることはしない。

必要容量はJPEG 1枚を2 MBとして計算する。試し撮り後は、JPEG品質が変わらない限りその実測値を使う。たとえば1枚2 MBで361枚なら約722 MBとなる。

手動では撮影間隔が1時間以下なら1時間あたり、1時間を超えて1日以下なら1日あたりの枚数と容量を表示する。1日を超える場合は何日ごとに1枚撮るかを表示する。

---

## 21. テスト仕様

### 21.1 単体テスト

以下をテストする。

- 次回撮影時刻計算
- 推定撮影枚数計算
- 終了判定
- 低バッテリー判定
- 低ストレージ判定
- ファイル名生成
- セッション状態遷移

### 21.2 実機テスト

以下は実機で確認するシナリオ。予定枚数と保存成功枚数を分けて扱う。

| 条件 | 確認内容 |
| --- | --- |
| 1分間隔、10分間 | 予定11枚に対する保存枚数と時刻 |
| 5分間隔、1時間、画面オフ | 予定13枚に対する保存枚数、撮影の継続と遅延 |
| 1時間間隔、24時間、充電中 | 予定25枚に対する保存枚数と時刻 |
| セッション中に端末を再起動 | 中断が通知され、アプリの再開操作で次回撮影を予約できること |

---

## 22. 受け入れ基準

- APKをビルドし、端末に直接インストールできる。
- カメラ権限を取得し、背面カメラで撮ったJPEGを撮影日時順に並べられるファイル名で保存できる。
- 撮影間隔、開始日時、終了条件を設定し、1時間間隔で1か月間の撮影を予約できる。
- 常駐通知と黒画面を表示できる。
- 撮影結果をログに記録し、撮影に失敗してもクラッシュせずに継続・一時停止・停止を判断できる。
- 端末再起動後に未完了セッションを検出できる。

---

## 23. ソースコードの配置

Kotlinのソースは [app/src/main/kotlin/com/example/longintervalcamera/](../app/src/main/kotlin/com/example/longintervalcamera/) にある。表示文言は [英語](../app/src/main/res/values/strings.xml) と [日本語](../app/src/main/res/values-ja/strings.xml) で管理する。

| ディレクトリ | 主な役割 |
| --- | --- |
| [ui](../app/src/main/kotlin/com/example/longintervalcamera/ui/) | 準備画面、撮影中画面、詳細設定、表示形式とテーマ |
| [data](../app/src/main/kotlin/com/example/longintervalcamera/data/) | 設定入力の検証、終了条件、セッションの状態管理 |
| [service](../app/src/main/kotlin/com/example/longintervalcamera/service/)・[scheduler](../app/src/main/kotlin/com/example/longintervalcamera/scheduler/) | 撮影の実行、アラーム、端末再起動時の処理 |
| [camera](../app/src/main/kotlin/com/example/longintervalcamera/camera/) | CameraXの接続、自動調整の安定待ち、JPEG撮影 |
| [storage](../app/src/main/kotlin/com/example/longintervalcamera/storage/)・[logging](../app/src/main/kotlin/com/example/longintervalcamera/logging/) | 画像とログの保存・読み出し、CSVの生成と解析 |
| [notification](../app/src/main/kotlin/com/example/longintervalcamera/notification/) | 進捗、完了、エラー、中断の通知 |
| [util](../app/src/main/kotlin/com/example/longintervalcamera/util/) | 撮影予定と枚数の計算、日時・電池残量・空き容量の処理 |

---

## 24. 主な処理の流れ

1. [MainActivity](../app/src/main/kotlin/com/example/longintervalcamera/MainActivity.kt) が [SetupPanel](../app/src/main/kotlin/com/example/longintervalcamera/ui/SetupPanel.kt) と [OptionsPanel](../app/src/main/kotlin/com/example/longintervalcamera/ui/OptionsPanel.kt) の設定を受け取り、[SessionForm](../app/src/main/kotlin/com/example/longintervalcamera/data/SessionForm.kt) による入力検証を経て開始を確認する。
2. [SessionRepository](../app/src/main/kotlin/com/example/longintervalcamera/data/SessionRepository.kt) に設定を保存し、[CaptureForegroundService](../app/src/main/kotlin/com/example/longintervalcamera/service/CaptureForegroundService.kt) が次の撮影を手配する。
3. サービス内で撮影準備の開始を待つ。1分以上の間隔で画面が完全に消灯した場合は [CaptureAlarmScheduler](../app/src/main/kotlin/com/example/longintervalcamera/scheduler/CaptureAlarmScheduler.kt) が起床用のアラームを予約する。[CaptureAlarmReceiver](../app/src/main/kotlin/com/example/longintervalcamera/scheduler/CaptureAlarmReceiver.kt) は保存済みの状態と予定時刻を照合してサービスに通知する。
4. [CameraCaptureManager](../app/src/main/kotlin/com/example/longintervalcamera/camera/CameraCaptureManager.kt) が撮影し、[ImageStorageManager](../app/src/main/kotlin/com/example/longintervalcamera/storage/ImageStorageManager.kt) が保存先を管理する。[CaptureLogger](../app/src/main/kotlin/com/example/longintervalcamera/logging/CaptureLogger.kt) が結果を記録する。
5. サービスが進捗を更新して継続・完了・一時停止・停止を判断し、[SessionNotifier](../app/src/main/kotlin/com/example/longintervalcamera/notification/SessionNotifier.kt) が通知を更新する。
6. [FolderActivity](../app/src/main/kotlin/com/example/longintervalcamera/FolderActivity.kt) と [LogActivity](../app/src/main/kotlin/com/example/longintervalcamera/LogActivity.kt) からセッションごとに画像とログを確認・共有できる。

---

## 25. 初期設計の記録

初期の実装依頼文、開発の優先順位、当時検討した機能は [v1.4.1タグに残る旧仕様書の第25〜27節](https://github.com/shiromatz/android-interval-timer-camera/blob/v1.4.1/docs/LongIntervalCamera_spec.md#25-codexへの実装指示) を参照。旧仕様書にある設定のエクスポートなど、当時の候補にはv1.4.1に含まれないものもある。
