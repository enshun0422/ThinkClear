# 思緒釐清器 ThinkClear

讀 AI 的回答、講義或自己的想法時，常常看不懂，卻說不出自己**哪裡**不懂，也就問不出好的追問。
ThinkClear 會標出文字裡可能不清楚的地方，讓你一段一段判斷「懂／不懂」，最後把不懂的部分整理成一份可以直接貼回去問 AI 的追問清單。看懂的詞會記進詞庫，用越久，多餘的提示越少。

JAVA 程式設計期末個人專題。

![邊看邊分析](screenshots/01_邊看邊分析.png)

## 功能

- **自動分析**：貼上文字後，用 8 種規則標出術語、公式／程式碼、長句、省略步驟、指涉不清、模糊用詞、沒有理由的結論、懸而未決的問題，並算出清晰度分數。
- **兩種讀法**：「邊看邊分析」一次讀一段（預設）；「一次掃描」列出整篇的提示。
- **我懂／不懂**：對每個提示做判斷（快捷鍵 K／U），判斷後自動跳到下一個。
- **手動標記**：規則沒抓到、但自己看不懂的地方，選取後按 `Ctrl+D`。
- **追問清單**：把「不懂」的項目組成問題，一鍵複製。
- **我的詞庫**：像檔案總管一樣分資料夾管理，預設依加入日期，也可以依字首或類型；可搜尋、刪除、重新命名、匯入匯出 CSV。
- **生詞本與紀錄**：記下不懂的詞與每次分析的分數。

詳細操作見 [使用說明.md](使用說明.md)。

## 環境

- Java 25（JavaSE-25，使用模組 `module-info.java`）
- Eclipse（專案設定已包含 `.project`、`.classpath`）
- 只用 JDK（Swing），沒有外部函式庫

## 執行

**Eclipse**：File → Import → Existing Projects into Workspace，選這個資料夾；Eclipse 會自動編譯到 `bin`，再執行 `thinkclear.App`。

**命令列**：

```powershell
javac -encoding UTF-8 -d bin src/module-info.java src/thinkclear/*.java
java -p bin -m ThinkClear/thinkclear.App
```

編譯過之後，也可以雙擊 `ThinkClear.bat` 開啟。

**可執行檔（不用安裝 Java）**：

```powershell
powershell -ExecutionPolicy Bypass -File packaging\build-exe.ps1
```

會產生 `dist\ThinkClear\` 資料夾（約 120 MB）和壓縮檔 `dist\ThinkClear-windows.zip`（約 80 MB）。資料夾裡有：
- `ThinkClear.exe`：一個很小的啟動程式（`packaging\Launcher.cs`，用 Windows 內建的 C# 編譯器編譯）
- `app\ThinkClear.jar`：程式本體
- `runtime\`：附帶的 Java 執行環境

把整個資料夾複製到別台 Windows 電腦，雙擊 `ThinkClear.exe` 就能用，不用另外安裝 Java。只複製 exe 是不能用的。

## 測試

```powershell
java -p bin -m ThinkClear/thinkclear.AnalyzerSelfTest
```

84 項自我測試（不用 JUnit），每條規則都有正常、邊界與錯誤輸入的案例，也包含詞庫的分組、改名、匯入匯出與舊檔轉換。

## 程式架構

| 類別 | 負責的工作 |
|------|-----------|
| `App` | 程式進入點；另有 `--dump`（命令列列出提示）與 `--snapshot`（產生截圖）兩個開發用功能 |
| `MainWindow` | Swing 主視窗：文字區、提示清單、各分頁、快捷鍵 |
| `Painters` | 提示底色、「不懂」底線、目前段落外框的畫筆 |
| `TextAnalyzer` | 核心：切段、切句、套用規則，輸出提示並計算清晰度分數 |
| `QuestionBuilder` | 把「不懂」的提示組成追問文字 |
| `TermFolders` | 詞庫依日期／字首／類型分資料夾 |
| `UserData` | 詞庫、生詞本、紀錄的讀寫（UTF-8 純文字檔） |
| `Csv` | CSV 一行的組合與解析 |
| `Issue`（record）、`IssueType`（enum）、`Mode`（enum） | 資料型別 |
| `AnalyzerSelfTest` | 自我測試 |

邏輯層（`TextAnalyzer`、`QuestionBuilder`、`TermFolders`、`UserData`）不碰介面，所以不開視窗就能測試。

## 資料位置

`%USERPROFILE%\.thinkclear\`，全部是純文字：`known_terms.csv`（詞庫）、`unknown_terms.csv`（生詞本）、`history.csv`（紀錄）。

## 來源與 AI 協作說明

- 沒有使用外部函式庫或他人的程式碼，只參考 JDK 官方 API 文件。
- 本專案在 AI 助理 Claude（Anthropic）的協助下完成：討論題目、擬定計畫、撰寫程式與自我測試、產生截圖，以及整理報告與簡報的初稿。
- 由我決定的部分：要解決的問題（看不懂 AI 的回答時不知道怎麼追問）、從遊戲改做工具、兩種讀法都做並以「邊看邊分析」為主、詞庫加上檔案管理並以日期為預設，以及審查計畫、實際試用與驗收。
