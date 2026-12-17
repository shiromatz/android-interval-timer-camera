# Android長期インターバル撮影アプリ 仕様書

## 1. 目的

Androidスマートフォンを、長期無人観測用のインターバル撮影カメラとして使う。

通常のタイムラプス動画作成アプリではなく、以下を重視する。

- 1か月などの長期期間にわたり、指定間隔で静止画を撮影する
- 撮影はアウトカメラのみ
- 画面表示を最小化し、消費電力を抑える
- 撮影成功・失敗をログに残す
- APKを手元の端末に直接インストールして使用する
- Google Play公開、ストア審査、広告、課金、クラウド同期は対象外
- JPEG群からの動画生成は本アプリの対象外とし、PC等の外部ツールで後処理する

---

## 2. 対象環境

### 2.1 開発環境

- Android Studio 最新安定版
- Kotlin
- Gradle Kotlin DSL
- minSdk: 26 以上
- targetSdk: 最新安定版でよい
- Jetpack Compose または通常の XML UI のどちらでも可
- カメラ実装は CameraX を使用する

### 2.2 実行環境

- ユーザー所有のAndroidスマートフォン1台
- アウトカメラ搭載端末
- 充電しながらの長期運用を想定
- APK直接インストール
- Google Play公開なし

---

## 3. 基本要件

### 3.1 必須機能

アプリは以下を満たすこと。

1. アウトカメラのみを使用する
2. 指定した開始日時から撮影を開始できる
3. 期間・終了日時・保存枚数・手動のいずれかを終了条件として撮影できる
4. 撮影間隔を指定できる
5. 例として「1か月間、1時間間隔」の設定が可能であること
6. 静止画をJPEGとして保存する
7. 撮影中は画面表示を最小化する
8. 撮影中は常駐通知を表示する
9. 撮影成功・失敗をログに残す
10. 撮影セッションの状態を永続化し、アプリ再起動後に状態を確認できる
11. 端末再起動後、自動再開は必須ではないが、未完了セッションを検出できること
12. JPEGファイル名は撮影日時順に辞書順ソートできる形式にする
13. 各セッションごとに保存フォルダを分ける

---

## 4. 非対象

以下は初期版では実装しない。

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

## 5. Android制約に基づく設計方針

### 5.1 Foreground Service を使用する

長期撮影中は、アプリが明示的に起動した foreground service を維持する。

完全に不可視のバックグラウンド撮影ではなく、ユーザーが明示的に開始した撮影セッションとして扱う。

### 5.2 Doze 対応

画面オフ・未操作・未充電などの条件では Android の Doze により通常のアラームやジョブは遅延される。

- 1分以上の間隔では、長期継続を優先し、従来どおり `AlarmManager` で次回撮影を1回ずつ予約する。
- 1分未満の間隔では、連続撮影中の待ち時間をフォアグラウンドサービス内で管理する。完全消灯時の間隔精度は保証しない。

### 5.3 再起動時の扱い

Androidのアラームは端末が再起動されるとクリアされる。

そのため、初期版では以下を実装する。

- セッション状態は永続化する
- 端末再起動後にアプリを開くと、未完了セッションを検出する
- 必要であれば「再開」ボタンで再予約する
- 自動再開は任意機能とする

---

## 6. アプリ名

仮称:

```text
LongIntervalCamera
```

パッケージ名:

```text
com.example.longintervalcamera
```

---

## 7. 画面仕様

### 7.1 メイン画面

セッションの状態に応じて、準備画面と撮影中画面を切り替える。

#### 準備画面（未設定・完了・停止・エラー停止）

上部の黄色い領域に、設定を1つの文として表示する（例:「今すぐ / 1分 ごとに / 30分 のあいだ撮る」、英語では "Shoot now / every 1 minute / for 30 minutes"）。値を押すと、下の領域がその値の入力欄に替わり、`決定` で戻る。

- 開始: `今すぐ` または `日時を指定`（分単位）。日時を指定すると「【12/18 6:00】から」と表示する。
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
- 文の下に、枚数と必要容量の目安、終わる時刻（枚数指定では最短の時刻）を表示する。手動では1時間または1日あたりの枚数を表示する。必要容量が空き容量を超える場合は警告する。
- 入力に誤りがある間は `設定を確認` と理由を表示し、`撮影開始` を押せなくする。
- 入力欄を開いていないときは、下の領域に次を並べる。
  - 試し撮り
  - 撮影中は画面を暗くする（オン・オフ）
  - 端末の確認: 問題がなければ充電状態と空き容量、問題があれば充電、空き容量、バッテリー最適化などの警告
  - 前回の撮影: 状態と枚数。エラーで停止した場合は理由と対処。押すと画像一覧を開く
- 右上のボタンから詳細設定画面を開く。
  - 保存先フォルダ名（空欄なら開始日時）
  - JPEG品質（初期値: 90）
  - 電池が少ないとき: この残量を下回る間は撮影を見送る（初期値: 10%）
  - 空き容量が少ないとき: この容量を下回ったら撮影を停止する（初期値: 1GB）
  - テーマ（端末に合わせる・ライト・ダーク。初期値: 端末に合わせる）
  - 省電力設定を開く

解像度は端末標準で固定する。画面の回転やテーマの変更で入力内容を失わない。

#### 撮影中画面（待機中・撮影中・一時停止中）

テーマによらず黒地とする。

- 上部に最新の画像（タップで開く）を大きく表示し、充電状態と空き容量、撮影時刻を重ねる。まだ画像がない場合はその旨を表示する。
- 次回撮影までの残り時間を、60目盛りのリングと予定時刻で表示する。一時停止中は状態を表示する。
- 撮影済み枚数 / 推定枚数、終了予定。枚数指定では残り枚数と次回予定から最短の終了見込みを更新し、一時停止中は残り枚数を表示する。手動では止めるまで続く旨を表示する。
- 失敗・見送りがあれば、最後に失敗した時刻または回数を表示する。失敗の理由と対処、一時停止の理由、バッテリー最適化の警告も表示する。
- 一時停止、画像、ログ、終了（確認あり）。一時停止中は `画面を暗くする` の代わりに `再開` を表示する。

### 7.2 試し撮り

- セッションと同じカメラ処理とJPEG品質で1枚撮影し、画面に表示する
- 画像は保存しない。表示後に一時ファイルを削除する
- 同じJPEG品質の間は、そのファイルサイズを必要容量の計算に使う
- 撮影中のセッションがある間は使えない

### 7.3 画像一覧

- 新しい順に3列のサムネイルで表示し、タップで画像を開く
- 共有と削除は、選択した画像だけを対象にする。削除前に確認する
- 以前のセッションの画像とログも開ける

### 7.4 ログ画面

- 新しい順に表示し、失敗・見送りだけに絞り込める
- CSVを他のアプリへ共有できる

### 7.5 表示言語と見た目

- 端末の言語が日本語の場合は日本語、それ以外は英語で表示する
- 英語表示での撮影結果は、`SUCCESS` などログの値をそのまま表示する。CSVの値は言語によらず変えない
- テーマはアプリ内で選べる。初期値では端末の設定に従う。黒画面はテーマによらず黒とする
- 端末の文字サイズの設定に従う。設定の文の値など大きな文字は、拡大の幅を抑え、長い値は1行に収まるよう縮める
- 書体はZen Maru Gothic（準備画面、詳細設定、画像一覧、ログ）と、撮影中画面の数字にSaira Semi Condensedを使う。どちらもアプリに含める

---

## 8. 黒画面仕様

### 8.1 BlackoutActivity

撮影中の画面表示を最小化するため、黒画面専用 Activity を用意する。

要件:

- 背景は完全な黒
- 画面上には最小限の状態表示のみ
  - 現在の状態だけを暗く小さく表示する。焼き付き防止のため位置を1分ごとにずらす
  - タップまたは戻る操作で、状態の詳細と閉じ方を8秒間表示する
- 画面輝度を最低にする
- 誤操作防止のため、終了操作は1.5秒の長押しと確認の二段階にする。戻る操作では閉じない

注意:

- 黒画面表示中は画面の点灯を維持する。秒単位の撮影では黒画面表示を推奨する。
- 端末の省電力設定によっては停止する可能性があるため、初回起動時にバッテリー最適化除外を案内する

---

## 9. 撮影仕様

### 9.1 カメラ

- CameraX を使用する
- `CameraSelector.DEFAULT_BACK_CAMERA` を使う
- インカメラは使わない
- プレビュー表示は必須ではない
- 1分以上の間隔では1枚ごとにカメラを接続し、撮影後に解放する。
- 秒単位ではCameraXの接続を再利用し、一時停止・停止・完了・エラー時に解放する。

### 9.2 撮影処理

1回の撮影処理は以下の順序で行う。

1. セッション状態を確認する
2. 期間・終了日時では撮影予定時刻が期限を過ぎていないこと、枚数指定では保存枚数が目標未満であることを確認する
3. バッテリー残量を確認する
4. 空き容量を確認する
5. JPEGファイル名を生成する
6. 未接続ならアウトカメラを初期化する
7. `ImageCapture.takePicture()` で撮影し、保存結果を待つ
8. 成功または失敗をログに記録する
9. 保存に成功した場合だけ枚数を増やす。目標に達したら完了し、それ以外は次回予定を計算して、終了条件に応じて完了、待機またはアラーム予約を行う。

---

## 10. ファイル保存仕様

### 10.1 保存先

共有Pictures配下に保存する。

例:

```text
Pictures/LongIntervalCamera/{session_id}/
```

Android 10以降のscoped storageに対応するため、共有PicturesへのJPEG保存はMediaStore経由で行う。

### 10.2 ファイル名

ファイル名は以下の形式とする。

```text
yyyyMMdd_HHmmss_SSS.jpg
```

例:

```text
20260505_140000_123.jpg
```

この形式により、ファイル名の辞書順ソートが撮影日時順と一致する。

### 10.3 セッションID

セッションIDは開始日時ベースで生成する。

```text
session_yyyyMMdd_HHmmss
```

例:

```text
session_20260505_120000
```

---

## 11. 動画生成について

本アプリでは動画生成を行わない。

多数のJPEGファイルからタイムラプス動画を作成する処理は、PCや他のアプリで後処理する。

推奨する前提:

- JPEGファイルはセッション単位で1フォルダに保存する
- JPEGファイル名は `yyyyMMdd_HHmmss_SSS.jpg` 形式にする
- `capture_log.csv` に `scheduled_time`, `actual_time`, `file_path` を記録する

PCで動画化する場合の例:

```bash
printf "file '%s'\n" *.jpg > files.txt
ffmpeg -f concat -safe 0 -i files.txt -r 24 -c:v libx264 -pix_fmt yuv420p timelapse.mp4
```

---

## 12. ログ仕様

### 12.1 ログ形式

CSVまたはJSON Linesで保存する。初期版はCSVでよい。

ファイル名:

```text
capture_log.csv
```

保存先:

```text
アプリ管理領域の capture_log.csv
```

ログはアプリのログ表示から確認できる。JPEG画像の保存先は共有Pictures配下とする。

### 12.2 ログ項目

CSV列:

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

撮影行の `scheduled_time` は予定時刻、`actual_time` はカメラに撮影を依頼する前に取得した時刻を示す。シャッター時刻と保存完了時刻はCSVに含めない。

### 12.3 result

```text
SUCCESS
SKIPPED_LOW_BATTERY
SKIPPED_LOW_STORAGE
FAILED_CAMERA_INIT
FAILED_CAPTURE
FAILED_SAVE
SESSION_COMPLETED
SESSION_STOPPED_BY_USER
```

---

## 13. セッション状態管理

### 13.1 保存方式

`SharedPreferences` に終了条件の種類を名前で保存する。期間・終了日時では絶対時刻、枚数では目標枚数、手動ではどちらも保存しない。旧版で種類が記録されていない場合は、保存済みの終了日時をそのまま期限にする。

複雑な履歴管理が必要になったら Room に移行する。

### 13.2 SessionConfig

Kotlin data class の例:

```kotlin
data class SessionConfig(
    val sessionId: String,
    val startTimeMillis: Long,
    val endCondition: EndCondition,
    val intervalMillis: Long,
    val saveDirectory: String,
    val jpegQuality: Int,
    val minBatteryPercent: Int,
    val minFreeSpaceBytes: Long,
    val blackoutModeEnabled: Boolean,
    val status: SessionStatus,
    val nextCaptureTimeMillis: Long?,
    val capturedCount: Int,
    val missedCount: Int,
    val lastCaptureTimeMillis: Long?,
    val lastResult: String?
)
```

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
- 次回撮影の待機とアラーム予約を重複させない。
- 繰り返しアラームは使わない
- 予定時刻を永続化する
- アプリ再起動時に未完了セッションを検出する

### 14.2 次回撮影時刻

次回撮影時刻は、原則として前回予定時刻に interval を足す。

```text
nextScheduledTime = previousScheduledTime + intervalMillis
```

ただし、端末スリープやDozeにより実際の撮影時刻が遅れた場合でも、予定時刻ベースで計算する。

例:

- 予定: 13:00
- 実撮影: 13:07
- 間隔: 1時間
- 次回予定: 14:00

これにより、遅延が累積しない。

### 14.3 遅延が大きい場合

現在時刻が次回予定時刻を大きく過ぎている場合、過去分を連続撮影で取り戻さない。

例:

- 予定: 13:00, 14:00, 15:00
- 端末停止後、復帰: 16:30

この場合、次回は 17:00 に設定する。秒単位でも同様に、10秒間隔で最初の撮影と保存に12秒かかった場合は、10秒後の回を飛ばして20秒後を次の予定とする。

---

## 15. 権限仕様

### 15.1 必須権限

Manifestに以下を設定する。

```xml
<uses-permission android:name="android.permission.CAMERA" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_CAMERA" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.WAKE_LOCK" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
```

必要に応じて以下も検討する。

```xml
<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />
```

ただし、1時間間隔の観測用途では秒単位の厳密性は不要なので、`SCHEDULE_EXACT_ALARM` を必須にしない設計を優先する。

### 15.2 実行時権限

初回起動時に以下を要求する。

- カメラ権限
- 通知権限
- 必要に応じてバッテリー最適化除外の案内

---

## 16. 通知仕様

撮影セッション中は常駐通知を表示する。

通知タイトル:

```text
LongIntervalCamera 撮影中
```

通知本文:

```text
次回撮影: 2026-05-05 14:00 / 撮影済み: 12枚
```

通知アクション:

- 一時停止（撮影中・待機中）
- 再開（一時停止中）

通知のタップでアプリを開く。誤操作を防ぐため、停止は通知に置かない。

次の場合は、常駐通知とは別の通知で知らせる。

- 期間・終了日時・目標保存枚数による完了
- 連続失敗または最終画像の保存が未確認の場合の一時停止
- エラーによる停止（理由と対処を含む）
- 端末の再起動による中断

---

## 17. エラー処理

### 17.1 カメラ初期化失敗

- ログに `FAILED_CAMERA_INIT` を記録
- 1回だけ短時間後にリトライしてよい
- 連続失敗回数が3回以上なら `ERROR` 状態にする

### 17.2 撮影失敗

- ログに `FAILED_CAPTURE` を記録
- 次回予定は通常どおり予約する
- 失敗分を直後に取り戻さない

### 17.2.1 撮影中の終了と一時停止

- カメラに撮影を依頼した後で終了または一時停止した場合は、その画像を枚数とログに記録してから止める
- 最大10秒を待つ。保存成功で目標に達したら完了を優先し、次の撮影を予約しない。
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

- 1分以上の間隔では撮影時だけカメラを開く
- 秒単位では開始確認時に発熱や電池消費について案内する
- 1秒間隔の場合のみ、開始確認画面で端末の発熱と、撮影や保存が追いつかず一部の撮影を飛ばす可能性について注意を促す
- プレビューは原則使わない
- 画面は黒画面または消灯
- 充電しながらの運用を推奨する

### 18.2 初回案内

初回起動時に以下を表示する。

```text
このアプリは長時間の定期撮影を行います。
端末の省電力機能により、画面オフ中や長時間放置中に撮影が遅延または停止する場合があります。
安定運用のため、バッテリー最適化から除外し、充電しながら使用してください。
```

---

## 19. UI文言

### 19.1 開始確認

```text
撮影セッションを開始します。

開始: 2026-05-05 12:00
終了: 2026-06-05 12:00
間隔: 1時間
推定撮影枚数: 744枚

撮影中は通知が表示されます。
端末の省電力設定により撮影時刻が遅れる場合があります。
```

### 19.2 停止確認

```text
撮影セッションを停止しますか？
停止後も撮影済み画像とログは保存されます。
```

---

## 20. 推定撮影枚数

期間・終了日時を指定した場合は開始日時、終了日時、間隔から推定枚数を計算する。

```text
estimatedCount = floor((endTime - startTime) / interval) + 1
```

例:

```text
30日間、1時間間隔 = 721枚
```

開始時刻と終了時刻の両方で撮影するため、単純な 30 × 24 = 720 より1枚多くなる場合がある。

枚数指定では初回が開始時刻なので、最短の所要時間は `(目標枚数 - 1) × 撮影間隔` となる。今回のセッションで保存に成功した累計を使い、既存ファイルや撮影後の削除は反映しない。失敗・見送り・一時停止で終了見込みは遅れる。撮れなかった分を続けて撮ることはしない。

必要容量の目安も表示する。手動では総枚数と総容量の代わりに1時間あたりの枚数と容量を表示する。JPEGは1枚2 MBと仮定し、試し撮りをした場合はその実サイズを使う。1枚2 MBなら、10秒間隔で1時間なら361枚、約722 MBとなる。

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

最低限、以下を行う。

#### 短時間テスト

- 間隔: 1分
- 期間: 10分
- 期待結果: 10〜11枚程度撮影される

#### 画面オフテスト

- 間隔: 5分
- 期間: 1時間
- 画面オフ
- 期待結果: 撮影が継続する、または遅延がログに残る

#### 充電長時間テスト

- 間隔: 1時間
- 期間: 24時間
- 充電接続
- 期待結果: 24〜25枚撮影される

#### 再起動テスト

- セッション中に端末を再起動
- アプリ起動
- 未完了セッションを検出
- 再開操作で次回撮影を予約できる

---

## 22. 受け入れ基準

初期版の完成条件は以下。

1. APKをビルドできる
2. Android端末に直接インストールできる
3. カメラ権限を要求できる
4. アウトカメラでJPEG撮影できる
5. 撮影間隔を指定できる
6. 開始日時と終了日時を指定できる
7. 1か月・1時間間隔の設定を保存できる
8. 撮影中に常駐通知が出る
9. 黒画面モードを表示できる
10. 撮影画像が保存される
11. 撮影ログが保存される
12. 撮影失敗時にアプリがクラッシュしない
13. 端末再起動後、未完了セッションを検出できる
14. JPEGファイルがファイル名順で撮影日時順に並ぶ
15. 動画生成機能を実装しない

---

## 23. 推奨ディレクトリ構成

```text
app/
  src/main/
    java/com/example/longintervalcamera/
      MainActivity.kt
      BlackoutActivity.kt
      FolderActivity.kt
      LogActivity.kt
      TestShotActivity.kt
      ui/
      notification/
        SessionNotifier.kt
      service/
        CaptureForegroundService.kt
      camera/
        CameraCaptureManager.kt
      scheduler/
        CaptureAlarmScheduler.kt
        CaptureAlarmReceiver.kt
      data/
        SessionConfig.kt
        SessionStatus.kt
        SessionRepository.kt
      logging/
        CaptureLogger.kt
      storage/
        ImageStorageManager.kt
      util/
        BatteryUtils.kt
        StorageUtils.kt
        TimeUtils.kt
    AndroidManifest.xml
```

---

## 24. 実装方針詳細

### 24.1 MainActivity

責務:

- 設定入力
- セッション開始
- セッション停止
- 状態表示
- 権限要求
- 黒画面起動

### 24.2 CaptureForegroundService

責務:

- 撮影セッション中の常駐処理
- 通知表示
- 撮影要求の受け取り
- 撮影後の次回予約
- 停止・一時停止処理

### 24.3 CaptureAlarmReceiver

責務:

- AlarmManagerからの通知を受け取る
- ForegroundServiceに撮影要求を渡す

### 24.4 CameraCaptureManager

責務:

- CameraX初期化
- アウトカメラ選択
- ImageCapture実行
- 撮影成功・失敗の結果返却

### 24.5 CaptureAlarmScheduler

責務:

- 次回撮影時刻の予約
- 既存予約のキャンセル
- Doze考慮のアラーム設定

### 24.6 SessionRepository

責務:

- セッション設定の保存
- セッション状態の更新
- アプリ起動時の状態復元

### 24.7 CaptureLogger

責務:

- CSVログ作成
- 各撮影結果の追記
- エラー内容の記録

---

## 25. Codexへの実装指示

以下をCodexに渡す。

```text
Build an Android Kotlin app named LongIntervalCamera.

The app is for personal sideload use only, not for Google Play distribution.

Purpose:
Create a long-duration interval camera app that captures still JPEG images using only the rear camera at a user-defined interval, for example once every hour for one month.

Core requirements:
- Kotlin Android app.
- Use CameraX for camera capture.
- Use only the rear camera.
- Save still images as JPEG files.
- User can configure:
  - start datetime
  - end datetime
  - interval value and unit
  - JPEG quality
  - minimum battery percentage
  - minimum free storage
  - blackout screen mode on/off
- The app must support long sessions such as 1 month with 1 hour interval.
- During a session, run a foreground service with a persistent notification.
- Show notification actions for pause and stop.
- Provide a black screen Activity with minimum brightness for low-power operation.
- Use AlarmManager for intervals of at least one minute. For shorter intervals, track elapsed time in the foreground service and skip missed shots.
- Do not use repeating alarms. Schedule the next capture after each capture.
- Store session state persistently using DataStore or SharedPreferences.
- Store a CSV log for each session.
- Each log row must include:
  session_id, scheduled_time, actual_time, result, file_path, battery_percent, free_space_bytes, error_type, error_message.
- Use CameraX ImageCapture.takePicture().
- Reuse the camera for intervals under one minute. Otherwise release it after each capture.
- If a capture fails, log the failure and continue with the next scheduled capture.
- If storage is too low, stop the session with an error.
- If battery is too low, skip the capture and schedule the next one.
- On app launch, detect unfinished sessions and allow the user to resume scheduling.
- On device reboot, automatic resume is optional, but unfinished session detection is required.
- The app must not crash if the camera is temporarily unavailable.
- Do not implement video generation. The app only captures and stores JPEG files.
- File names must be sortable by capture datetime using yyyyMMdd_HHmmss_SSS.jpg.

Suggested package:
com.example.longintervalcamera

Suggested modules/classes:
- MainActivity
- BlackoutActivity
- CaptureForegroundService
- CaptureAlarmReceiver
- CaptureAlarmScheduler
- CameraCaptureManager
- SessionConfig
- SessionStatus
- SessionRepository
- CaptureLogger
- ImageStorageManager
- BatteryUtils
- StorageUtils
- TimeUtils

Use a simple UI. Functionality and reliability are more important than visual design.
```

---

## 26. 実装上の優先順位

### Phase 1: 最小実用版

- カメラ権限
- アウトカメラ撮影
- JPEG保存
- 手動撮影テスト
- 1分間隔テスト
- CSVログ

### Phase 2: 長期撮影版

- 開始日時・終了日時
- 1時間間隔対応
- Foreground Service
- AlarmManager
- 黒画面
- バッテリー・空き容量チェック

### Phase 3: 安定運用版

- 再起動後の未完了セッション検出
- リトライ制御
- 詳細ログ
- 保存フォルダ表示
- 設定エクスポート

---

## 27. 最終判断

この用途では、動画タイムラプスアプリではなく、長期観測用の静止画インターバル撮影アプリとして設計するべきである。

Google Play公開なしなら、仕様はかなり単純化できる。重要なのは、ストア審査対応ではなく、次の3点である。

1. Foreground Service + 通知で明示的に撮影中であること
2. 撮影間隔に応じてサービス内の待機とAlarmManagerを使い分けること
3. 撮影成功・失敗・遅延をすべてログに残すこと

この仕様なら、Codexで段階的に実装させる対象として現実的である。
