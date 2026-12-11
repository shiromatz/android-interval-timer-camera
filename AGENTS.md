# Project Policy

Project release profile: release-managed
Commit policy: auto


## 共通開発環境の方針

- [プロジェクトの移行計画](docs/local-development-environment.md)を参照する。共通計画の正本はこの端末の E:\Work\dev-environment にあるREADME文書。
- 現在は計画段階。既存環境の移動・削除、参照先の切替、環境変数や起動コードの変更を、この記載だけで実行しない。
- 新規取得前に共通領域の同一バージョン・同一リビジョンを確認する。Pythonの新規venvはE:\Caches\venvsのプロジェクト・用途別領域に作り、依存定義はソース側に保持する。共通の1環境へ統合しない。
- 未改変の取得物と、原本・認証・独自設定・モデル変換記録・制作データを分ける。ツールが必要とするnode_modulesやビルド出力の標準配置を維持する。
- 移行では版を更新せず、旧配置を残して実際の参照先と既存の検証結果を確認する。削除・バックアップ除外・本番公開は移行と分けて判断する。
