# InsaneAE 1.1.4 + ACO API v5 連携 テストビルド（Forge 1.20.1）

動作確認用のテストビルドです。正式な配布物ではありません。

- ファイル: `insaneae-1.20.1-1.1.4_aco-v5pr.jar`（mods.toml の version も `1.1.4_aco-v5pr`）
- SHA256: `SHA256SUMS.txt` を参照
- ソース: ブランチ `feat/aco-v5-bigint-api` のコミット `4a3d22fc2307dda8e7a4f1b866ee6137847a49d8`
  （本家 taikun24/InsaneAE `main` の `af19132`（1.1.4）に 1 コミットを追加したもの）
- ビルド: `bash ./gradlew :1.20.1-forge:clean :1.20.1-forge:build --no-build-cache -Pmod_version=1.1.4_aco-v5pr`
  （テスト 32 件、失敗 0 件）

## ACO との連携の順番

1. ACO 3.x の API v5 があれば v5 を使う
2. なければ本家の ACO 1.5.x 経路を使う
3. ACO がなければ InsaneAE 内部の処理で動く

ACO の依存範囲は本家と同じ `[1.5.12,)` です（ACO 3.0.0 も範囲内）。

## 未確認の範囲

実機（マルチプレイ・大規模クラフト）での動作はまだ確かめていません。

ライセンスは本家と同じ LGPL-3.0 です。
