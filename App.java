import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer; // Webサーバー（ブラウザの要求に返事をする仕組み）の機能を使います。
import java.io.IOException; // ファイルを読み書きできなかったときのエラーを扱います。
import java.net.InetSocketAddress; // ポート番号（通信の窓口の番号）を指定する機能を使います。
import java.net.URLDecoder; // 【追加】URL で変換された文字を元に戻す機能を使います。
import java.nio.charset.StandardCharsets; // 【追加】UTF-8（日本語も扱える文字の表し方）を指定するために使います。
import java.nio.file.Files; // Java 標準のファイル操作を使います。
import java.nio.file.Path; // ファイルの場所を指定します。
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList; // 【追加】項目を後から足せる一覧を作る機能を使います。
import java.util.List; // 【追加】項目を順番に並べて持つ一覧の型を使います。
public class App { // App という名前でプログラムをまとめます。
    static final String DATABASE_URL = "jdbc:sqlite:todos.db";
    static final Path CSV_FILE = Path.of("todos.csv");

    public static void main(String[] args) throws Exception {
        initializeDatabase();
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/", App::handleRequest);
        server.createContext("/api/todos", exchange -> { // Todo 一覧を JSON（データ交換用の文字形式）で返す入口です。
            if (!exchange.getRequestURI().getPath().equals("/api/todos")) { // 似た名前のアクセス先は従来の処理に渡します。
                handleRequest(exchange); // 既存の処理で応答します。
                return; // JSON を返す処理には進みません。
            } // アクセス先の確認を終えます。
            try { // 応答が終わったら通信を閉じます。
                if (!exchange.getRequestMethod().equals("GET")) { // GET（取得の要求）だけを受け付けます。
                    exchange.getResponseHeaders().set("Allow", "GET"); // 受け付ける方法を伝えます。
                    exchange.sendResponseHeaders(405, -1); // 許可されていない方法には本文を付けずに返します。
                    return; // 一覧の取得には進みません。
                } // 要求方法の確認を終えます。
                List<Todo> todos; // 取得した Todo を入れる一覧です。
                try (Connection database = DriverManager.getConnection(DATABASE_URL)) { // SQLite に接続します。
                    todos = readTodos(database); // 画面と同じ方法で全件を取得します。
                } catch (SQLException e) { // データベースの操作に失敗した場合です。
                    System.err.println("Todo 一覧を取得できませんでした: " + e.getMessage()); // サーバー側に失敗の理由を表示します。
                    exchange.sendResponseHeaders(500, -1); // サーバーで問題が起きたことを伝えます。
                    return; // 一覧の送信には進みません。
                } // データベースからの取得を終えます。
                StringBuilder json = new StringBuilder("["); // JSON の配列（項目の並び）を開きます。
                for (Todo todo : todos) { // Todo を1件ずつ取り出します。
                    if (json.length() > 1) { // すでに項目がある場合です。
                        json.append(','); // 項目の間にカンマを入れます。
                    } // 区切りの処理を終えます。
                    json.append("{\"title\":\"").append(escapeJson(todo.getTitle())) // タイトルを JSON 用に整えて入れます。
                            .append("\",\"done\":").append(todo.isDone()).append('}'); // 完了状態を true または false で入れます。
                } // 全件を JSON に入れ終えます。
                json.append(']'); // JSON の配列を閉じます。
                byte[] body = json.toString().getBytes(StandardCharsets.UTF_8); // 日本語も扱える UTF-8 で送信データを作ります。
                exchange.getResponseHeaders().set("Content-Type", "application/json"); // 応答の形式を JSON と伝えます。
                exchange.sendResponseHeaders(200, body.length); // 成功を示す番号と本文の長さを送ります。
                exchange.getResponseBody().write(body); // JSON の本文を送ります。
            } finally { // 応答後に後片付けします。
                exchange.close(); // この要求への通信を閉じます。
            } // 後片付けを終えます。
        }); // JSON を返す入口の登録を終えます。
        server.start();
        System.out.println("サーバー起動: http://localhost:8080 （止めるときは Ctrl+C）");
    }

    static void handleRequest(HttpExchange exchange) throws IOException {
        try (Connection database = DriverManager.getConnection(DATABASE_URL)) {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod(); // 【追加】GET（表示の要求）か POST（入力の送信）かを取り出します。
            String message; // 返す文字を入れる変数（値を入れておく場所）を先に用意します。
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8"); // 通常の文字として返すことと、UTF-8（日本語も扱える文字の表し方）をブラウザに伝えます。
            if (path.equals("/add") && method.equals("POST")) { // 【追加】「/add」への入力の送信を受け付けます。
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8); // 【追加】送られてきた中身を文字として受け取ります。
                String value = body.substring(5); // 【追加】先頭の「todo=」の5文字を取り除きます。
                String title = URLDecoder.decode(value, StandardCharsets.UTF_8); // ★変更 送信用に変換された文字を元に戻し、やることの内容にします。
                if (!title.isEmpty()) { // ★変更 内容が空でないときだけ追加します。
                    try (PreparedStatement insert = database.prepareStatement("INSERT INTO todos (title) VALUES (?)")) {
                        insert.setString(1, title);
                        insert.executeUpdate();
                    }
                } // 【追加】空かどうかで分ける処理はここまでです。
                exchange.getResponseHeaders().set("Location", "/"); // 【追加】ブラウザに戻り先を伝えます。
                exchange.sendResponseHeaders(303, -1); // 【追加】戻り先を表示するよう伝え、返事の本文は送りません。
                exchange.close(); // 【追加】この要求への返事を終えます。
                return; // 【追加】この要求の処理をここで終えます。
            } else if (path.equals("/done") && method.equals("GET")) { // ★追加 「完了」のリンクを開いたときの処理です。
                String query = exchange.getRequestURI().getQuery(); // ★追加 「?」の後ろの文字を受け取ります。
                if (query != null && query.startsWith("id=") && query.length() > 3) { // ★追加 「id=」の後ろに文字があるか確かめます。
                    try { // ★追加 番号への変換を試します。
                        long id = Long.parseLong(query.substring(3));
                        try (PreparedStatement update = database.prepareStatement("UPDATE todos SET done = 1 WHERE id = ?")) {
                            update.setLong(1, id);
                            update.executeUpdate();
                        }
                    } catch (NumberFormatException e) { // ★追加 整数に変えられなかったときは何も変えません。
                    } // ★追加 番号への変換を試す処理はここまでです。
                } // ★追加 「id=」の後ろに文字があるときの処理はここまでです。
                exchange.getResponseHeaders().set("Location", "/"); // ★追加 ブラウザに戻り先を伝えます。
                exchange.sendResponseHeaders(303, -1); // ★追加 戻り先を開くよう伝え、返事の本文は送りません。
                exchange.close(); // ★追加 この要求への返事を終えます。
                return; // ★追加 この要求の処理をここで終えます。
            } else if (path.equals("/delete") && method.equals("GET")) { // ★追加 「削除」のリンクを開いたときの処理です。
                String query = exchange.getRequestURI().getQuery(); // ★追加 「?」の後ろの文字を受け取ります。
                if (query != null && query.startsWith("id=") && query.length() > 3) { // ★追加 「id=」の後ろに文字があるか確かめます。
                    try { // ★追加 番号への変換を試します。
                        long id = Long.parseLong(query.substring(3));
                        try (PreparedStatement delete = database.prepareStatement("DELETE FROM todos WHERE id = ?")) {
                            delete.setLong(1, id);
                            delete.executeUpdate();
                        }
                    } catch (NumberFormatException e) { // ★追加 整数に変えられなかったときは何も変えません。
                    } // ★追加 番号への変換を試す処理はここまでです。
                } // ★追加 「id=」の後ろに文字があるときの処理はここまでです。
                exchange.getResponseHeaders().set("Location", "/"); // ★追加 ブラウザに戻り先を伝えます。
                exchange.sendResponseHeaders(303, -1); // ★追加 戻り先を開くよう伝え、返事の本文は送りません。
                exchange.close(); // ★追加 この要求への返事を終えます。
                return; // ★追加 この要求の処理をここで終えます。
            } else if (path.equals("/")) { // 【追加】「/」を開いたときに入力欄と一覧を表示します。
                List<Todo> todos = readTodos(database);
                String filter = "all"; // 指定がなければ全部を表示します。
                String query = exchange.getRequestURI().getRawQuery();
                if (query != null) {
                    for (String parameter : query.split("&")) {
                        if (parameter.startsWith("filter=")) {
                            String value = parameter.substring("filter=".length());
                            if (value.equals("pending") || value.equals("done")) {
                                filter = value;
                            }
                            break;
                        }
                    }
                }
                List<Todo> visibleTodos = new ArrayList<>();
                int completedCount = 0;
                for (Todo todo : todos) {
                    boolean done = todo.isDone();
                    if (done) {
                        completedCount++; // 進捗は常に全 Todo を対象にします。
                    }
                    if (filter.equals("all") || done == filter.equals("done")) {
                        visibleTodos.add(todo); // 条件に合う Todo を表示用の一覧に加えます。
                    }
                }
                String html = "<!doctype html><html lang='ja'><head>"; // ★追加 日本語のページとして書き始めます。
                html += "<meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>";
                html += "<title>わたしのTodo</title>"; // ★追加 ブラウザのタブに表示する名前です。
                html += """
                        <style>
                          :root {
                            --ink: rgba(0, 0, 0, 0.88);
                            --muted: var(--ink);
                            --accent: #0071E3;
                            --accent-dark: #0066CC;
                            --accent-border: #CCE3F9;
                            --line: #d9dce6;
                            --surface: #F2F8FE;
                            --track: #E0EEFC;
                            --radius: 0.75rem;
                          }
                          *, *::before, *::after { box-sizing: border-box; }
                          body {
                            margin: 0;
                            min-height: 100vh;
                            min-height: 100svh;
                            display: flex;
                            flex-direction: column;
                            justify-content: center;
                            align-items: center;
                            padding: clamp(0.75rem, 4vw, 3rem) clamp(0.75rem, 4vw, 2rem);
                            position: relative;
                            isolation: isolate;
                            background: linear-gradient(125deg, rgb(255 255 255 / 0.31), transparent 52%, rgb(8 54 125 / 0.24))
                              var(--accent);
                            color: var(--ink);
                            font-family: system-ui, -apple-system, "Hiragino Sans", "Yu Gothic", sans-serif;
                            font-weight: 350;
                            line-height: 1.6;
                          }
                          .background-waves {
                            position: fixed;
                            inset: 0;
                            z-index: -1;
                            overflow: hidden;
                            pointer-events: none;
                          }
                          .background-wave {
                            position: absolute;
                            left: 50%;
                            width: max(125%, 66rem);
                            aspect-ratio: 3 / 1;
                            transform: translateX(-50%) scaleX(var(--wave-direction, 1));
                            clip-path: polygon(0 35%, 12% 22.2%, 22.9% 18.1%, 33.3% 20.7%, 43.5% 27.8%,
                              54% 37%, 64.4% 44.9%, 73.9% 48.5%, 82.9% 46.8%, 91.6% 38.7%, 100% 23%,
                              100% 70%, 91.6% 84.4%, 82.9% 92.4%, 73.7% 94.8%, 63.8% 92.7%, 53% 87%,
                              42.6% 78.4%, 32.6% 70%, 22.5% 64.7%, 11.8% 65.4%, 0 75%);
                            clip-path: shape(from 0 35%,
                              curve to 54% 37% with 21% 5% / 36% 21%,
                              curve to 100% 23% with 72% 53% / 86% 56%,
                              vline to 70%,
                              curve to 53% 87% with 86% 100% / 72% 99%,
                              curve to 0 75% with 35% 74% / 21% 50%, close);
                          }
                          .background-wave:nth-child(1) {
                            top: -18%;
                            left: 46%;
                            background: linear-gradient(150deg, #b3d9fc, #75baf7 48%, #4a9ff0);
                          }
                          .background-wave:nth-child(2) {
                            top: 13%;
                            --wave-direction: -1;
                            background: linear-gradient(205deg, #79baf6, #3b91e6 46%, #1970ce);
                          }
                          .background-wave:nth-child(3) {
                            bottom: 1%;
                            left: 54%;
                            background: linear-gradient(145deg, #4ca4f0, #2873cd 48%, #104b9a);
                          }
                          main {
                            width: 100%;
                            max-width: 48rem;
                            padding: clamp(32px, 8vw, 88px);
                            background: #fff;
                            border: 1px solid var(--track);
                            border-radius: 12px;
                            box-shadow: 0 0.75rem 2.5rem rgb(29 33 50 / 0.07);
                          }
                          h1, h2, p { margin: 0; }
                          h1 {
                            margin-bottom: 1.5rem;
                            font-size: clamp(32px, 5vw, 36px);
                            font-weight: 600;
                            line-height: 1.25;
                          }
                          h2 { font-size: 1.125rem; font-weight: 600; line-height: 1.4; }
                          .progress-summary {
                            margin-bottom: clamp(1.75rem, 5vw, 2.5rem);
                            padding: clamp(1rem, 4vw, 1.5rem);
                            border: 1px solid var(--line);
                            border-radius: var(--radius);
                            background: var(--surface);
                          }
                          .progress-details {
                            display: flex;
                            flex-wrap: wrap;
                            align-items: center;
                            justify-content: space-between;
                            gap: 0.25rem 1rem;
                            margin-bottom: 0.75rem;
                          }
                          .progress-count { color: var(--muted); font-size: 0.9375rem; }
                          .progress-rate {
                            color: var(--accent-dark);
                            font-weight: 600;
                            font-variant-numeric: tabular-nums;
                          }
                          .progress-rate[data-percent='100'] { color: rgb(227, 0, 0); }
                          .progress-rate strong { font-size: 1.5rem; font-weight: 750; }
                          progress {
                            --progress-fill: var(--accent);
                            display: block;
                            width: 100%;
                            height: 0.5rem;
                            appearance: none;
                            overflow: hidden;
                            border: 0;
                            border-radius: 1rem;
                            background: var(--track);
                            color: var(--progress-fill);
                          }
                          progress[value='100'] { --progress-fill: rgb(227, 0, 0); }
                          progress::-webkit-progress-bar { background: var(--track); }
                          progress::-webkit-progress-value { border-radius: 1rem; background: var(--progress-fill); }
                          progress::-moz-progress-bar { border-radius: 1rem; background: var(--progress-fill); }
                          .task-form {
                            display: grid;
                            grid-template-columns: minmax(0, 1fr) auto;
                            align-items: end;
                            gap: 0.5rem 0.75rem;
                            margin: 1rem 0;
                          }
                          .task-form label {
                            grid-column: 1 / -1;
                            color: var(--muted);
                            font-size: 0.875rem;
                            font-weight: 400;
                          }
                          .task-form input, .task-form button {
                            min-height: 2.75rem;
                            padding: 0.5rem 0.75rem;
                            border: 1px solid var(--line);
                            border-radius: 0.5rem;
                            font: inherit;
                          }
                          .task-form input { width: 100%; min-width: 0; color: var(--ink); }
                          .task-form button {
                            padding-inline: 1rem;
                            border-color: var(--accent);
                            background: var(--accent);
                            color: #fff;
                            font-weight: 600;
                            cursor: pointer;
                          }
                          .task-form button:hover { background: var(--accent-dark); }
                          :focus-visible { outline: 2px solid var(--accent); outline-offset: 3px; }
                          .task-list {
                            margin: 0;
                            padding: 0;
                            border: 1px solid var(--line);
                            border-radius: var(--radius);
                            list-style: none;
                          }
                          .task-row {
                            display: grid;
                            grid-template-columns: minmax(0, 1fr) auto;
                            align-items: center;
                            column-gap: clamp(0.5rem, 2vw, 1rem);
                            padding: 0.625rem 1rem;
                          }
                          .task-row + .task-row { border-top: 1px solid var(--line); }
                          .task-title { overflow-wrap: anywhere; font-weight: 550; }
                          .task-title s { color: var(--muted); font-weight: 400; text-decoration-color: rgb(227, 0, 0); }
                          .task-actions { display: flex; gap: 0.375rem; white-space: nowrap; }
                          .task-filters { display: flex; flex-wrap: wrap; gap: 0.375rem; margin-bottom: 0.75rem; }
                          .task-actions a, .task-filters a {
                            display: inline-flex;
                            min-height: 2.75rem;
                            align-items: center;
                            justify-content: center;
                            padding: 0.25rem 0.625rem;
                            border-radius: 0.5rem;
                            color: var(--muted);
                            font-size: 0.875rem;
                            font-weight: 550;
                            text-decoration: none;
                          }
                          .task-actions a:first-child {
                            color: var(--accent-dark);
                            background: var(--surface);
                          }
                          .task-actions a:hover, .task-filters a:hover { background: var(--track); }
                          .task-filters a { font-weight: 450; }
                          .task-filters a[aria-current='true'] {
                            background: var(--surface);
                            color: var(--accent-dark);
                            font-weight: 500;
                          }
                          .empty-state {
                            padding: 1.5rem 1rem;
                            border: 1px solid var(--line);
                            border-radius: var(--radius);
                            color: var(--muted);
                            text-align: center;
                          }
                        </style>
                        </head><body>
                        <div class='background-waves' aria-hidden='true'>
                          <span class='background-wave'></span>
                          <span class='background-wave'></span>
                          <span class='background-wave'></span>
                        </div>
                        <main><h1>わたしのTodo</h1>
                        """; // 一覧ページの見た目と、共通して使う色・余白を定義します。
                StringBuilder taskList = new StringBuilder(); // 一覧の表示部分を組み立てます。
                if (todos.isEmpty()) { // ★追加 Todo が0件のときに案内を表示します。
                    taskList.append("<p class='empty-state'>やることは、いまゼロです</p>");
                } else if (visibleTodos.isEmpty()) {
                    taskList.append("<p class='empty-state'>この条件に該当するTodoはありません</p>");
                } else {
                    taskList.append("<ul class='task-list' role='list'>");
                    for (Todo todo : visibleTodos) { // 条件に合う Todo だけを表示します。
                        String title = todo.getTitle(); // ★変更 一覧に表示するタイトルを取り出します。
                        if (todo.isDone()) { // ★変更 完了した Todo かどうかを調べます。
                            title = "<s>" + title + "</s>"; // ★変更 完了した Todo のタイトルに打ち消し線を付けます。
                        } // ★変更 完了かどうかで分ける処理はここまでです。
                        taskList.append("<li class='task-row'><span class='task-title'>" + title
                                + "</span><span class='task-actions'>"
                                + " <a href='/done?id=" + todo.getId() + "'>完了</a>" // ★追加 Todo の番号を完了リンクに入れます。
                                + " <a href='/delete?id=" + todo.getId() + "'>削除</a></span></li>"); // 削除リンクと一覧の行を閉じます。
                    } // 【追加】1件ずつ取り出す処理はここまでです。
                    taskList.append("</ul>");
                }
                int totalCount = todos.size(); // ★追加 一覧にある Todo の総数を読み取ります。
                long completionPercent = 0; // ★追加 Todo が0件のときは0%と表示します。
                if (totalCount > 0) {
                    completionPercent = Math.round(completedCount * 100.0 / totalCount); // ★追加 完了した割合を四捨五入します。
                }
                html += "<section class='progress-summary' aria-label='進捗'><div class='progress-details'>"
                        + "<p class='progress-count'>" + totalCount + "件中" + completedCount + "件 完了</p>"
                        + "<p class='progress-rate' data-percent='" + completionPercent + "'>完了率 <strong>"
                        + completionPercent + "%</strong></p></div>"
                        + "<progress aria-label='完了率' max='100' value='" + completionPercent + "'></progress></section>";
                html += """
                        <section aria-labelledby='task-list-heading'>
                          <h2 id='task-list-heading'>タスク一覧</h2>
                          <form class='task-form' method='post' action='/add'>
                            <label for='todo-title'>新しいタスク</label>
                            <input id='todo-title' name='todo'>
                            <button type='submit'>追加</button>
                          </form>
                        """; // 一覧と入力欄をまとめて表示します。
                html += "<nav class='task-filters' aria-label='タスクの表示条件'>"
                        + "<a href='/?filter=pending'" + (filter.equals("pending") ? " aria-current='true'" : "") + ">未完了</a>"
                        + "<a href='/?filter=done'" + (filter.equals("done") ? " aria-current='true'" : "") + ">完了</a>"
                        + "<a href='/?filter=all'" + (filter.equals("all") ? " aria-current='true'" : "") + ">全部</a>"
                        + "</nav>";
                html += taskList + "</section></main></body></html>";
                message = html; // 【変更】入力欄と箇条書きを返す内容にします。
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8"); // 【追加】HTMLとして表示することと、日本語の文字の表し方をブラウザに伝えます。
            } else { // ★変更 「/add」への送信と「/」の表示のどちらにも当てはまらない場合です。
                message = "ページが見つかりません";
            } // 【追加ここまで】
            byte[] body = message.getBytes("UTF-8"); // 文字をUTF-8（日本語も扱える文字の表し方）のバイト列（送信用の数値の並び）に変えます。
            exchange.sendResponseHeaders(200, body.length); // 200（成功を表す番号）と、送るデータの長さを伝えます。
            exchange.getResponseBody().write(body); // 用意したデータをブラウザへ送ります。
            exchange.getResponseBody().close(); // 返事を書き込むための出口を閉じます。
        } catch (SQLException e) {
            System.err.println("Todo のデータベース操作に失敗しました: " + e.getMessage());
            byte[] body = "データベースを操作できませんでした".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(500, body.length);
            exchange.getResponseBody().write(body);
        } finally {
            exchange.close();
        }
    }

    static String escapeJson(String text) { // JSON の文字列を壊さない表記に変えます。
        StringBuilder escaped = new StringBuilder(); // 変換した文字を順に入れます。
        for (int i = 0; i < text.length(); i++) { // タイトルを1文字ずつ調べます。
            char character = text.charAt(i); // 今回調べる文字を取り出します。
            switch (character) { // 文字に応じて変換方法を選びます。
                case '"' -> escaped.append("\\\""); // 二重引用符の前にバックスラッシュを付けます。
                case '\\' -> escaped.append("\\\\"); // バックスラッシュを2つ重ねます。
                case '\n' -> escaped.append("\\n"); // 改行を JSON の改行表記に変えます。
                case '\r' -> escaped.append("\\r"); // 復帰（行の先頭に戻る文字）を JSON 用に変えます。
                case '\t' -> escaped.append("\\t"); // タブを JSON のタブ表記に変えます。
                default -> { // 上に当てはまらない文字を扱います。
                    if (character < 0x20) { // 残りの制御文字（画面にそのまま表示されない文字）を調べます。
                        escaped.append(String.format("\\u%04x", (int) character)); // 文字の番号を JSON の表記にして入れます。
                    } else { // そのまま使える文字の場合です。
                        escaped.append(character); // 文字をそのまま入れます。
                    } // その他の文字の処理を終えます。
                } // 個別に扱わなかった文字の処理を終えます。
            } // 今回の文字の変換を終えます。
        } // タイトルの全文字を処理し終えます。
        return escaped.toString(); // JSON に入れられる形のタイトルを返します。
    } // 文字の変換を終えます。

    static List<Todo> readTodos(Connection database) throws SQLException {
        List<Todo> todos = new ArrayList<>();
        try (Statement select = database.createStatement();
             ResultSet rows = select.executeQuery("SELECT id, title, done FROM todos ORDER BY id")) {
            while (rows.next()) {
                Todo todo = new Todo(rows.getLong("id"), rows.getString("title"));
                todo.setDone(rows.getBoolean("done"));
                todos.add(todo);
            }
        }
        return todos;
    }

    static void initializeDatabase() throws SQLException, IOException {
        try (Connection database = DriverManager.getConnection(DATABASE_URL);
             Statement setup = database.createStatement()) {
            database.setAutoCommit(false); // テーブルの作成と旧データの移行をまとめて確定します。
            try {
                setup.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS todos ("
                                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                                + "title TEXT NOT NULL, "
                                + "done INTEGER NOT NULL DEFAULT 0 CHECK (done IN (0, 1)))");
                int version;
                try (ResultSet result = setup.executeQuery("PRAGMA user_version")) {
                    result.next();
                    version = result.getInt(1);
                }
                if (version == 0) {
                    importCsv(database);
                    setup.executeUpdate("PRAGMA user_version = 1"); // CSV を再び読み込まないように記録します。
                }
                database.commit();
            } catch (SQLException | IOException | RuntimeException e) {
                database.rollback();
                throw e;
            }
        }
    }

    static void importCsv(Connection database) throws SQLException, IOException {
        if (Files.notExists(CSV_FILE)) {
            return;
        }
        try (PreparedStatement insert = database.prepareStatement(
                "INSERT INTO todos (id, done, title) VALUES (?, ?, ?) ON CONFLICT(id) DO NOTHING")) {
            for (String line : Files.readAllLines(CSV_FILE, StandardCharsets.UTF_8)) { // UTF-8 で1行ずつ読みます。
                String[] fields = line.split(",", 3); // 最初のカンマ2つで番号・完了状態・タイトルに分けます。
                long id = Long.parseLong(fields[0]); // 番号の文字を整数に変えます。
                String title = fields[2]; // 保存されたタイトルを取り出します。
                if (title.startsWith("\"") && title.endsWith("\"") && title.length() >= 2) { // 引用符で囲まれたタイトルを調べます。
                    title = title.substring(1, title.length() - 1).replace("\"\"", "\""); // 外側の引用符を外し、内側の引用符を1つずつに戻します。
                } // 引用符を元に戻す処理を終えます。
                StringBuilder restoredTitle = new StringBuilder(); // タイトルを元の文字に戻すための入れ物を用意します。
                for (int i = 0; i < title.length(); i++) { // 保存されたタイトルを1文字ずつ読みます。
                    char character = title.charAt(i); // いま読んでいる文字を取り出します。
                    if (character == '\\' && i + 1 < title.length()) { // 保存時に置き換えた文字の印を調べます。
                        char escaped = title.charAt(i + 1); // 印の次の文字で元の文字を判断します。
                        if (escaped == 'n' || escaped == 'r' || escaped == '\\') { // 保存時に置き換えた3種類の文字だけを戻します。
                            character = escaped == 'n' ? '\n' : escaped == 'r' ? '\r' : '\\'; // 改行またはバックスラッシュに戻します。
                            i++; // 次の文字は読み取り済みなので飛ばします。
                        } // 元の文字に戻す処理を終えます。
                    } // 置き換えの印を確認し終えます。
                    restoredTitle.append(character); // 復元した文字をタイトルに足します。
                } // タイトルの復元を終えます。
                insert.setLong(1, id);
                insert.setInt(2, fields[1].equals("1") ? 1 : 0);
                insert.setString(3, restoredTitle.toString());
                insert.executeUpdate();
            }
        }
    }
} // App のプログラムはここまでです。

class Todo { // ★変更 1件分の Todo が持つ情報と操作をまとめます。
    private final long id; // ★変更 Todo の番号を持ちます。
    private final String title; // ★変更 やることの内容を持ちます。
    private boolean done; // ★変更 終わったかどうかを持ちます。

    Todo(long id, String title) { // ★変更 新しい Todo を作るときに番号と内容を受け取ります。
        this.id = id; // ★変更 受け取った番号を覚えます。
        this.title = title; // ★変更 受け取った内容を覚えます。
        this.done = false; // ★変更 新しい Todo は未完了から始めます。
    } // ★変更 Todo を作るときの準備はここまでです。

    long getId() { // ★変更 番号を読み出す処理です。
        return id; // ★変更 覚えている番号を返します。
    } // ★変更 番号を読み出す処理はここまでです。

    String getTitle() { // ★変更 やることの内容を読み出す処理です。
        return title; // ★変更 覚えている内容を返します。
    } // ★変更 内容を読み出す処理はここまでです。

    boolean isDone() { // ★変更 終わったかどうかを読み出す処理です。
        return done; // ★変更 終わったかどうかを返します。
    } // ★変更 完了状態を読み出す処理はここまでです。

    void setDone(boolean done) { // ★変更 終わったかどうかを書き換える処理です。
        this.done = done; // ★変更 受け取った値で書き換えます。
    } // ★変更 完了状態を書き換える処理はここまでです。
} // ★変更 Todo の定義はここまでです。
