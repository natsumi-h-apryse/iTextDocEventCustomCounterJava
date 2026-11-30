# iText ドキュメントイベントカウンター実装サンプル(Java)

参照: [iText KB「Volume Counter FAQs」](https://kb.itextpdf.com/itext/volume-counter-faqs)

.NET(C#)版: [iTextDocEventCustomCounterDotNet](https://github.com/natsumi-h-apryse/iTextDocEventCustomCounterDotNet)(同じシナリオ・同じログ形式)

## 1. 使用バージョン(2026-11-30 時点で確認)

| artifact                                                 | version | 確認元                                                                        |
| -------------------------------------------------------- | ------- | ----------------------------------------------------------------------------- |
| com.itextpdf:kernel / layout / forms / commons ほか Core | 9.8.1   | Maven Central `maven-metadata.xml` の latest                                  |
| com.itextpdf:html2pdf (pdfHTML)                          | 6.3.4   | Maven Central(親 POM は root 9.8.0。依存モジュールは pom.xml で 9.8.1 に固定) |
| com.itextpdf:cleanup (pdfSweep)                          | 5.0.8   | Maven Central(親 POM は root 9.8.0)                                           |
| com.itextpdf.licensing:licensing-base                    | 4.2.9   | repo.itextsupport.com(`itext.version=9.8.0` でビルド)                         |

## 2. ディレクトリ構成

```
pom.xml
poc.properties.example          ライセンスパス設定の例(コピーして poc.properties に)
src/main/java/com/example/itextevent/
  Main.java                     エントリポイント。ハンドラ登録、全シナリオ実行、summary.json 出力
  PdfEventLogger.java           IEventHandler 実装。JSON Lines 出力、スレッドセーフ、例外を握りつぶさず記録
  EventIntrospector.java        イベントの public な引数なし getter をすべて呼び出して記録
  Json.java                     依存なしの最小 JSON シリアライザ
  PocConfig.java                環境変数、システムプロパティ、poc.properties の順で設定を解決
  LicenseLoader.java            LicenseKey.loadLicenseFile。キーの中身はログに出さない
  Scenarios.java                検証シナリオ(a: PdfDocument 直接、b: Splitter/Merger、c: アドオン、s3: サブクラス、d: 並行、e: ハンドラ例外)
  TestPdfs.java                 テスト用 PDF を生成(合成データのみ)
  EventAwarePdfDocument.java    open(PdfVersion) をオーバーライドした PdfDocument サブクラス
  CustomPdfDocumentEvent.java   custom-read / custom-write イベント(IEvent)
out/<run>/events.jsonl          実行ログ(JSON Lines)。最新の全シナリオ版は out/run6-split-by-2-20261130-190558/
out/<run>/summary.json          シナリオ別の集計
out/<run>/pdf/                  生成した PDF
```

## 3. ビルドと実行

```bash
# ライセンスパスは環境変数で指定(コードには書かない)
export ITEXT_LICENSE_FILE=/path/to/itext-trial-license.json
mvn -q compile exec:java

```

環境変数の代わりに `-Ditext.license.file=...` か `poc.properties` でも指定できます。出力先は `POC_OUTPUT_DIR` で変更でき、既定は `./out` です。

## 4. ドキュメントイベントの数え方

**本 POC の前提: ドキュメントイベントの件数 = `ITextCoreProductEvent` が `IEventHandler` に届いた回数。**

- `ITextCoreProductEvent` は `PdfDocument` のコンストラクタ内(`PdfDocument.open()`)で、**PdfDocument 1インスタンスにつき1回**発火します。
- 利用者が作った PdfDocument も、iText が内部で作った PdfDocument も対象です。内部で作る例は、PdfSplitter の出力や pdfHTML の変換先です。
- そのため、利用者コードで `new PdfDocument(...)` の回数を数える方法では、数え漏れが出ます。たとえば PdfSplitter の出力や `HtmlConverter.convertToPdf` は、利用者コードに `new` が現れません。

### ログ(events.jsonl)での数え方

数えるのは、`"kind":"event"` かつ `"eventClass":"com.itextpdf.kernel.actions.events.ITextCoreProductEvent"`(`"isITextCoreProductEvent":true`)の行です。

```bash
jq -r 'select(.kind=="event" and .isITextCoreProductEvent) | .scenario' events.jsonl | sort | uniq -c
```

数えない行は次のとおりです。

| 行                                                                                                                                | 理由                                                                                                                      |
| --------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------- |
| `kind: marker` / `info` / `handlerError`                                                                                          | POC が書いた区切り行と補足行。`info` の `documentClass: PdfDocument` もイベントではない                                   |
| `ConfirmEvent`                                                                                                                    | `ITextCoreProductEvent` を包んだ確認用のイベント。`getEventType()` が同じ `process-pdf` を返すので、値で数えると2倍になる |
| `LinkDocumentIdEvent`、`FlushPdfDocumentEvent`、`AddFingerPrintEvent`、`NumberOfPagesStatisticsEvent`、`SizeOfPdfStatisticsEvent` | 内部処理と統計のためのイベント(`eventType: null`)                                                                         |

アドオンは、Core とは別のイベントを出します。pdfHTML は `PdfHtmlProductEvent`(`convert-html`)、pdfSweep は `PdfSweepProductEvent`(`cleanup-pdf`)です。

### イベントから取れる情報

| getter                                  | 内容                                                                                            |
| --------------------------------------- | ----------------------------------------------------------------------------------------------- |
| `getEventType()`                        | `"process-pdf"`(定数 `ITextCoreProductEvent.PROCESS_PDF`)                                       |
| `getSequenceId().getId()`               | その PdfDocument の `getDocumentIdWrapper().getId()` と同じ値。どの文書のイベントかを特定できる |
| `getConfirmationType()`                 | `ON_DEMAND`(読込のみ)、`ON_CLOSE`(書込あり)                                                     |
| `getProductName()` / `getProductData()` | `itext-core`、publicProductName=Core、version=9.8.1                                             |

## 5. 操作別のドキュメントイベント数(`ITextCoreProductEvent` の件数)

| 操作                                                           | 件数 | 内訳                                                       |
| -------------------------------------------------------------- | ---- | ---------------------------------------------------------- |
| PDF を読み込み、フォームフィールドを列挙                       | 1    | 読込 1                                                     |
| 新規 PDF を作成                                                | 1    | 書込 1                                                     |
| 既存 PDF を読込・編集して別ファイルに保存(同一インスタンス)    | 1    | 読込+書込 1                                                |
| PdfSplitter: 2ページを1ページずつ分割                          | 3    | 入力 1 + 出力 2(Splitter 内部で生成)                       |
| PdfSplitter: 4ページを2ページずつ分割                          | 3    | 入力 1 + 出力 2                                            |
| PdfMerger: 新規出力に A と B をマージ                          | 3    | 出力 1 + 入力 2                                            |
| PdfMerger: A を B にマージ(B を読込+書込の1インスタンスで開く) | 2    | B 1 + A 1                                                  |
| pdfHTML: `HtmlConverter.convertToPdf`                          | 1    | 変換先 1(pdfHTML 内部で生成)。別に `PdfHtmlProductEvent` 1 |
| pdfSweep: `PdfCleaner.autoSweepCleanUp`                        | 1    | 読込+書込 1。別に `PdfSweepProductEvent` 1                 |
| 4スレッドで並行に新規作成                                      | 4    | 各スレッド 1                                               |

PdfSplitter の件数は **1 + 出力ファイル数**、PdfMerger の件数は**渡した PdfDocument の数**になります。PdfMerger は PdfDocument を内部で生成しません。

## 6. カウンターの実装

```java
public final class PdfDocumentCounter implements IEventHandler {
    private static final Logger LOG = Logger.getLogger(PdfDocumentCounter.class.getName());
    private final AtomicLong count = new AtomicLong();

    @Override
    public void onEvent(IEvent event) {
        try {
            if (event instanceof ITextCoreProductEvent e) {   // ConfirmEvent を除外するためクラスで判定
                long n = count.incrementAndGet();
                LOG.info(String.format("document event #%d documentId=%d mode=%s thread=%s",
                        n, e.getSequenceId().getId(), e.getConfirmationType(),
                        Thread.currentThread().getName()));
            }
        } catch (RuntimeException ex) {
            LOG.log(Level.WARNING, "PdfDocumentCounter failed", ex);   // 再スローしない
        }
    }

    public long count() {
        return count.get();
    }
}

EventManager.getInstance().register(new PdfDocumentCounter());
```

- **ハンドラ内の例外は必ず捕捉する:** `EventManager.onEvent` は、ハンドラから投げられた RuntimeException を再スローします。捕捉しないと PDF 処理が止まります。
- **ハンドラは同期的に呼ばれる:** PdfDocument を生成したスレッドで同期的に呼ばれます。重い処理は避けてください。業務処理ごとに集計したい場合は、ThreadLocal で処理名を紐付けられます。
- **登録は JVM 全体に効く:** `EventManager` は JVM 全体で1つのシングルトンです。登録すると、アプリ内のすべての PdfDocument が対象になります。
- **コードの流れ:** 本 POC では `Main.java` で `register` し、iText が `PdfDocument.open()` から `EventManager.onEvent()` を呼び、そこから `PdfEventLogger.onEvent()` が呼ばれます。
