import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer; // Webサーバー（ブラウザの要求に返事をする仕組み）の機能を使います。
import java.io.IOException; // ファイルを読み書きできなかったときのエラーを扱います。
import java.net.InetSocketAddress; // ポート番号（通信の窓口の番号）を指定する機能を使います。
import java.net.URLDecoder; // 【追加】URL で変換された文字を元に戻す機能を使います。
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets; // 【追加】UTF-8（日本語も扱える文字の表し方）を指定するために使います。
import java.nio.file.Files; // Java 標準のファイル操作を使います。
import java.nio.file.Path; // ファイルの場所を指定します。
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList; // 【追加】項目を後から足せる一覧を作る機能を使います。
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List; // 【追加】項目を順番に並べて持つ一覧の型を使います。
import java.util.Map;
import java.util.TreeSet;
public class App { // App という名前でプログラムをまとめます。
    static final String DATABASE_URL = "jdbc:sqlite:todos.db";
    static final Path CSV_FILE = Path.of("todos.csv");
    static final String DEFAULT_APP_TITLE = "わたしのTodo";
    static final ZoneId APP_TIME_ZONE = ZoneId.of("Asia/Tokyo");
    record Theme(String key, String name, String color) {}
    static final List<Theme> THEMES = List.of(
            new Theme("blue", "青", "#0071E3"),
            new Theme("red", "赤", "#9E003A"),
            new Theme("orange", "オレンジ", "#FF8A00"),
            new Theme("green", "緑", "#00823B"),
            new Theme("purple", "紫", "#8A00D9"));
    // web_reservation_calendar_clean.svg の図形をアプリ内に埋め込みます。
    static final String CALENDAR_ICON_SVG = """
                    <svg xmlns="http://www.w3.org/2000/svg" width="100" height="100" viewBox="0 0 100 100">
                      <g fill="THEME_COLOR">
                        <path fill-rule="evenodd" d="
                          M 16 25
                          H 24.5 V 29.5
                          C 24.5 34.8 28.0 38 33 38
                          C 38 38 41.5 34.8 41.5 29.5
                          V 25 H 58.5 V 29.5
                          C 58.5 34.8 62 38 67 38
                          C 72 38 75.5 34.8 75.5 29.5
                          V 25 H 84
                          C 89 25 93 29 93 34
                          V 87 C 93 92 89 96 84 96
                          H 16 C 11 96 7 92 7 87
                          V 34 C 7 29 11 25 16 25 Z
                          M 14 43 V 85
                          C 14 87.2 15.8 89 18 89
                          H 82 C 84.2 89 86 87.2 86 85
                          V 43 Z" />
                        <rect x="27.5" y="11.5" width="11" height="22" rx="5.5" />
                        <rect x="61.5" y="11.5" width="11" height="22" rx="5.5" />
                        <rect x="22.5" y="48.5" width="9" height="9" rx="2.2" />
                        <rect x="37.8" y="48.5" width="9" height="9" rx="2.2" />
                        <rect x="53.2" y="48.5" width="9" height="9" rx="2.2" />
                        <rect x="68.5" y="48.5" width="9" height="9" rx="2.2" />
                        <rect x="22.5" y="62.5" width="9" height="9" rx="2.2" />
                        <rect x="37.8" y="62.5" width="9" height="9" rx="2.2" />
                        <rect x="53.2" y="62.5" width="9" height="9" rx="2.2" />
                        <rect x="68.5" y="62.5" width="9" height="9" rx="2.2" />
                        <rect x="22.5" y="76.5" width="9" height="9" rx="2.2" />
                        <rect x="37.8" y="76.5" width="9" height="9" rx="2.2" />
                        <rect x="53.2" y="76.5" width="9" height="9" rx="2.2" />
                        <rect x="68.5" y="76.5" width="9" height="9" rx="2.2" />
                      </g>
                    </svg>
                    """;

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
                Map<String, String> parameters = parseForm(body); // タイトルと締切日時を UTF-8 で読み取ります。
                String title = parameters.getOrDefault("todo", "");
                Todo todo = new Todo(0, title, System.currentTimeMillis());
                todo.setCategory(parameters.getOrDefault("category", ""));
                try {
                    setDeadline(todo, parameters);
                } catch (DateTimeParseException e) {
                    sendInvalidDeadline(exchange);
                    return;
                }
                if (!title.isEmpty()) { // ★変更 内容が空でないときだけ追加します。
                    try (PreparedStatement insert = database.prepareStatement(
                            "INSERT INTO todos (title, created_at, due_date, due_time, category) "
                                    + "SELECT ?, ?, ?, ?, ? WHERE ? IS NULL OR EXISTS (SELECT 1 FROM categories WHERE name = ?)")) {
                        insert.setString(1, title);
                        insert.setLong(2, todo.getCreatedAt()); // 登録日時を保存し、再起動後も同じ順に並べられるようにします。
                        insert.setString(3, todo.getDueDate() == null ? null : todo.getDueDate().toString()); // 未設定は NULL として保存します。
                        insert.setString(4, todo.getDueTime() == null ? null : todo.getDueTime().toString());
                        insert.setString(5, todo.getCategory());
                        insert.setString(6, todo.getCategory());
                        insert.setString(7, todo.getCategory());
                        if (insert.executeUpdate() == 0) {
                            sendCategoryError(exchange, "カテゴリが変更または削除されています。画面を更新して選び直してください");
                            return;
                        }
                    }
                } // 【追加】空かどうかで分ける処理はここまでです。
                exchange.getResponseHeaders().set("Location", "/"); // 【追加】ブラウザに戻り先を伝えます。
                exchange.sendResponseHeaders(303, -1); // 【追加】戻り先を表示するよう伝え、返事の本文は送りません。
                exchange.close(); // 【追加】この要求への返事を終えます。
                return; // 【追加】この要求の処理をここで終えます。
            } else if ((path.equals("/categories/add") || path.equals("/categories/rename")
                    || path.equals("/categories/delete")) && method.equals("POST")) {
                Map<String, String> parameters = parseForm(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                String name = parameters.getOrDefault("name", "").strip();
                String categoryFilter = parameters.getOrDefault("categoryFilter", "");
                if (name.isEmpty()) {
                    sendCategoryError(exchange, "カテゴリ名を入力してください");
                    return;
                }
                if (path.equals("/categories/add")) {
                    try (PreparedStatement insert = database.prepareStatement(
                            "INSERT INTO categories (name) VALUES (?) ON CONFLICT(name) DO NOTHING")) {
                        insert.setString(1, name);
                        insert.executeUpdate();
                    }
                } else if (path.equals("/categories/rename")) {
                    String oldName = parameters.getOrDefault("oldName", "").strip();
                    if (oldName.isEmpty() || !changeCategory(database, oldName, name)) {
                        sendCategoryError(exchange, "カテゴリが見つからないか、同じ名前が既に登録されています");
                        return;
                    }
                    if (categoryFilter.equals(oldName)) {
                        categoryFilter = name;
                    }
                } else {
                    changeCategory(database, name, null);
                    if (categoryFilter.equals(name)) {
                        categoryFilter = "";
                    }
                }
                exchange.getResponseHeaders().set("Location", listUrl(parameters.getOrDefault("filter", "all"),
                        parameters.getOrDefault("sort", "newest"), parameters.getOrDefault("q", ""), categoryFilter)
                        + "&manageCategories=true");
                exchange.sendResponseHeaders(303, -1);
                return;
            } else if (path.equals("/app-title") && method.equals("POST")) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                Map<String, String> parameters = parseForm(body);
                String title = parameters.getOrDefault("title", "");
                if (!title.isBlank()) { // 空欄や空白だけの場合は、現在のタイトルを保ちます。
                    try (PreparedStatement update = database.prepareStatement(
                            "INSERT INTO app_settings (key, value) VALUES ('title', ?) "
                                    + "ON CONFLICT(key) DO UPDATE SET value = excluded.value")) {
                        update.setString(1, title);
                        update.executeUpdate();
                    }
                }
                exchange.getResponseHeaders().set("Location", listUrl(parameters.getOrDefault("filter", "all"),
                        parameters.getOrDefault("sort", "newest"), parameters.getOrDefault("q", ""),
                        parameters.getOrDefault("categoryFilter", "")));
                exchange.sendResponseHeaders(303, -1);
                return;
            } else if (path.equals("/theme")) {
                if (!method.equals("POST")) {
                    exchange.getResponseHeaders().set("Allow", "POST");
                    exchange.sendResponseHeaders(405, -1);
                    return;
                }
                Map<String, String> parameters = parseForm(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                Theme theme = findTheme(parameters.getOrDefault("theme", ""));
                if (theme == null) {
                    byte[] error = "テーマカラーは5色から選択してください".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(400, error.length);
                    exchange.getResponseBody().write(error);
                    return;
                }
                try (PreparedStatement update = database.prepareStatement(
                        "INSERT INTO app_settings (key, value) VALUES ('theme', ?) "
                                + "ON CONFLICT(key) DO UPDATE SET value = excluded.value")) {
                    update.setString(1, theme.key());
                    update.executeUpdate();
                }
                exchange.getResponseHeaders().set("Location", listUrl(parameters.getOrDefault("filter", "all"),
                        parameters.getOrDefault("sort", "newest"), parameters.getOrDefault("q", ""),
                        parameters.getOrDefault("categoryFilter", "")) + "&settings=true");
                exchange.sendResponseHeaders(303, -1);
                return;
            } else if (path.equals("/edit") && method.equals("POST")) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                Map<String, String> parameters = parseForm(body);
                String title = parameters.getOrDefault("title", "");
                if (!title.isBlank()) { // 空欄や空白だけの場合は、保存済みのタイトルを変更しません。
                    try {
                        long id = Long.parseLong(parameters.getOrDefault("id", ""));
                        for (Todo todo : readTodos(database)) {
                            if (todo.getId() == id) {
                                if (parameters.containsKey("dueDate") || parameters.containsKey("dueTime")) {
                                    try {
                                        setDeadline(todo, parameters);
                                    } catch (DateTimeParseException e) {
                                        sendInvalidDeadline(exchange);
                                        return; // 日時が不正な場合はタイトルも含めて保存しません。
                                    }
                                }
                                if (parameters.containsKey("category")) {
                                    todo.setCategory(parameters.get("category"));
                                }
                                todo.setTitle(title); // ID が一致する Todo のタイトルを Java 側で置き換えます。
                                try (PreparedStatement update = database.prepareStatement(
                                        "UPDATE todos SET title = ?, due_date = ?, due_time = ?, category = ? WHERE id = ? "
                                                + "AND (? IS NULL OR EXISTS (SELECT 1 FROM categories WHERE name = ?))")) {
                                    update.setString(1, todo.getTitle());
                                    update.setString(2, todo.getDueDate() == null ? null : todo.getDueDate().toString());
                                    update.setString(3, todo.getDueTime() == null ? null : todo.getDueTime().toString());
                                    update.setString(4, todo.getCategory());
                                    update.setLong(5, todo.getId());
                                    update.setString(6, todo.getCategory());
                                    update.setString(7, todo.getCategory());
                                    if (update.executeUpdate() == 0) {
                                        sendCategoryError(exchange, "カテゴリまたはTodoが変更されています。画面を更新して選び直してください");
                                        return;
                                    } // 完了状態・登録日時・他の Todo は更新しません。
                                }
                                break;
                            }
                        }
                    } catch (NumberFormatException e) {
                        // ID が不正な場合は何も変更しません。
                    }
                }
                exchange.getResponseHeaders().set("Location", listUrl(parameters.getOrDefault("filter", "all"),
                        parameters.getOrDefault("sort", "newest"), parameters.getOrDefault("q", ""),
                        parameters.getOrDefault("categoryFilter", "")));
                exchange.sendResponseHeaders(303, -1);
                return;
            } else if (path.equals("/delete-completed")) {
                if (!method.equals("POST")) {
                    exchange.getResponseHeaders().set("Allow", "POST");
                    exchange.sendResponseHeaders(405, -1);
                    return;
                }
                Map<String, String> parameters = parseForm(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                if (!parameters.getOrDefault("confirmed", "").equals("yes")) {
                    byte[] error = "確認画面で一括削除を承認してください".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(400, error.length);
                    exchange.getResponseBody().write(error);
                    return;
                }
                try (PreparedStatement delete = database.prepareStatement("DELETE FROM todos WHERE done = 1")) {
                    delete.executeUpdate(); // 表示条件にかかわらず完了済みだけを削除し、未完了・カテゴリは保持します。
                }
                exchange.getResponseHeaders().set("Location", listUrl(parameters.getOrDefault("filter", "all"),
                        parameters.getOrDefault("sort", "newest"), parameters.getOrDefault("q", ""),
                        parameters.getOrDefault("categoryFilter", "")));
                exchange.sendResponseHeaders(303, -1);
                return;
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
                TreeSet<String> categories = readCategories(database);
                String filter = "all"; // 指定がなければ全部を表示します。
                String sort = "newest"; // 指定がなければ新しい順で表示します。
                String keyword = ""; // 空欄ならキーワードによる絞り込みをしません。
                String selectedCategory = ""; // 空文字はカテゴリを限定しない「すべて」です。
                Long editingId = null;
                boolean editingAppTitle = false;
                boolean managingCategories = false;
                boolean confirmingCompletedDeletion = false;
                boolean showingSettings = false;
                String query = exchange.getRequestURI().getRawQuery();
                if (query != null) {
                    for (String parameter : query.split("&")) {
                        if (parameter.startsWith("filter=")) {
                            String value = parameter.substring("filter=".length());
                            if (value.equals("pending") || value.equals("done")) {
                                filter = value;
                            }
                        } else if (parameter.startsWith("sort=")) {
                            String value = parameter.substring("sort=".length());
                            if (value.equals("newest") || value.equals("name")) {
                                sort = value;
                            }
                        } else if (parameter.startsWith("q=")) {
                            keyword = URLDecoder.decode(parameter.substring(2), StandardCharsets.UTF_8);
                        } else if (parameter.startsWith("category=")) {
                            selectedCategory = URLDecoder.decode(parameter.substring("category=".length()), StandardCharsets.UTF_8).strip();
                        } else if (parameter.startsWith("edit=")) {
                            try {
                                editingId = Long.parseLong(parameter.substring("edit=".length()));
                            } catch (NumberFormatException e) {
                                // ID が不正な場合は通常の一覧を表示します。
                            }
                        } else if (parameter.equals("editAppTitle=true")) {
                            editingAppTitle = true;
                        } else if (parameter.equals("manageCategories=true")) {
                            managingCategories = true;
                        } else if (parameter.equals("confirmDeleteCompleted=true")) {
                            confirmingCompletedDeletion = true;
                        } else if (parameter.equals("settings=true")) {
                            showingSettings = true;
                        }
                    }
                }
                if (!selectedCategory.isEmpty() && !categories.contains(selectedCategory)) {
                    selectedCategory = ""; // 削除済みのカテゴリへの古いリンクは「すべて」に戻します。
                }
                List<Todo> visibleTodos = new ArrayList<>();
                int completedCount = 0;
                for (Todo todo : todos) {
                    boolean done = todo.isDone();
                    if (done) {
                        completedCount++; // 進捗は常に全 Todo を対象にします。
                    }
                    if ((filter.equals("all") || done == filter.equals("done"))
                            && todo.getTitle().contains(keyword)
                            && (selectedCategory.isEmpty() || selectedCategory.equals(todo.getCategory()))) {
                        visibleTodos.add(todo); // 条件に合う Todo を表示用の一覧に加えます。
                    }
                }
                if (sort.equals("name")) {
                    visibleTodos.sort(Comparator.comparing(Todo::getTitle).thenComparingLong(Todo::getId));
                } else {
                    // 同時刻の Todo と、登録日時のない旧データは登録順の ID で並べます。
                    visibleTodos.sort(Comparator.comparingLong(Todo::getCreatedAt)
                            .thenComparingLong(Todo::getId).reversed());
                }
                String appTitle = readAppTitle(database);
                Theme theme = readTheme(database);
                String escapedAppTitle = escapeHtml(appTitle); // 見出し・タブ・入力欄で同じ値を使います。
                String html = "<!doctype html><html lang='ja'><head>"; // ★追加 日本語のページとして書き始めます。
                html += "<meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>";
                html += "<title>" + escapedAppTitle + "</title>";
                html += "<style>:root {" + themeVariables(theme) + "}";
                html += """
                          :root {
                            --ink: rgba(0, 0, 0, 0.88);
                            --muted: var(--ink);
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
                            background: linear-gradient(125deg, var(--background-highlight), transparent 52%, var(--background-shade))
                              var(--background-base);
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
                            background: linear-gradient(150deg, var(--wave-1-start), var(--wave-1-middle) 48%, var(--wave-1-end));
                          }
                          .background-wave:nth-child(2) {
                            top: 13%;
                            --wave-direction: -1;
                            background: linear-gradient(205deg, var(--wave-2-start), var(--wave-2-middle) 46%, var(--wave-2-end));
                          }
                          .background-wave:nth-child(3) {
                            bottom: 1%;
                            left: 54%;
                            background: linear-gradient(145deg, var(--wave-3-start), var(--wave-3-middle) 48%, var(--wave-3-end));
                          }
                          main {
                            width: 100%;
                            max-width: 48rem;
                            padding: clamp(32px, 8vw, 88px);
                            background: #fff;
                            border: 1px solid var(--track);
                            border-radius: 12px;
                            box-shadow: 0 0.75rem 2.5rem var(--card-shadow);
                          }
                          h1, h2, p { margin: 0; }
                          h1 {
                            margin-bottom: 1.5rem;
                            font-size: clamp(32px, 5vw, 36px);
                            font-weight: 600;
                            line-height: 1.25;
                          }
                          h2 { font-size: 1.125rem; font-weight: 600; line-height: 1.4; }
                          #task-list-heading { font-size: 24px; color: var(--accent-text); }
                          .app-heading {
                            display: grid;
                            grid-template-columns: minmax(0, 1fr) auto;
                            align-items: last baseline;
                            gap: 0.75rem;
                            margin-bottom: 1.5rem;
                          }
                          .app-heading h1 { margin-bottom: 0; overflow-wrap: anywhere; }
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
                          .task-controls-form + .task-controls-form { margin-top: 24px; }
                          .task-creator { margin-top: 48px; }
                          .task-search { margin-top: 24px; }
                          .task-settings { margin-top: 24px; }
                          .theme-options { margin: 1rem 0 0; padding: 0; border: 0; min-width: 0; }
                          .theme-options legend { padding: 0; font-size: 0.875rem; font-weight: 400; }
                          .theme-swatches { display: flex; flex-wrap: wrap; gap: 0.5rem; margin-top: 0.5rem; }
                          .theme-option { display: inline-flex; align-items: center; gap: 0.375rem; min-height: 2.75rem; padding: 0.5rem 0.625rem; border: 1px solid var(--line); border-radius: 0.5rem; background: #fff; color: var(--ink); font: inherit; font-size: 0.875rem; font-weight: 400; cursor: pointer; }
                          .theme-option:hover, .theme-option[aria-pressed='true'] { background: var(--surface); }
                          .theme-option[aria-pressed='true'] { border-color: var(--accent); }
                          .theme-option::after { content: '✓'; visibility: hidden; color: var(--accent-dark); }
                          .theme-option[aria-pressed='true']::after { visibility: visible; }
                          .theme-swatch { width: 1.125rem; height: 1.125rem; flex: none; border-radius: 50%; background: var(--swatch-color); }
                          .task-add-form { margin: 1rem 0 0; }
                          .task-add-form > label:not(:first-child) { margin-top: calc(24px - 0.5rem); }
                          .task-list-heading { display: flex; align-items: center; justify-content: space-between; gap: 1rem; margin-bottom: 1rem; }
                          .task-list-heading h2 { margin: 0; }
                          .task-add-trigger {
                            position: relative;
                            display: grid;
                            width: 2.75rem;
                            height: 2.75rem;
                            min-width: 2.75rem;
                            min-height: 2.75rem;
                            place-items: center;
                            box-sizing: border-box;
                            padding: 0;
                            border: 1px solid var(--accent);
                            border-radius: 50%;
                            background: var(--accent);
                            color: #fff;
                            font: inherit;
                            font-size: 1.75rem;
                            line-height: 1;
                            cursor: pointer;
                          }
                          .task-add-trigger > span {
                            position: absolute;
                            inset: 0;
                            display: flex;
                            align-items: center;
                            justify-content: center;
                            line-height: 1;
                            transform: translateY(-3px);
                          }
                          .task-add-trigger:hover { background: var(--accent-hover); }
                          .task-create-dialog {
                            width: min(32rem, calc(100% - 2rem));
                            max-height: calc(100% - 2rem);
                            overflow: auto;
                            margin: auto;
                            padding: clamp(1.25rem, 5vw, 2rem);
                            border: 1px solid var(--line);
                            border-radius: var(--radius);
                            color: var(--ink);
                            box-shadow: 0 1rem 3rem rgb(0 0 0 / 0.2);
                          }
                          .task-create-dialog::backdrop { background: rgb(0 0 0 / 0.48); }
                          .task-create-dialog-heading { display: flex; align-items: center; justify-content: space-between; gap: 1rem; }
                          .task-create-dialog-heading h2 { color: var(--accent-dark); }
                          .task-create-dialog-close {
                            display: grid;
                            width: 2.75rem;
                            min-height: 2.75rem;
                            place-items: center;
                            padding: 0;
                            border: 0;
                            border-radius: 50%;
                            background: transparent;
                            color: var(--muted);
                            font: inherit;
                            font-size: 1.5rem;
                            cursor: pointer;
                          }
                          .task-create-dialog-close:hover { background: var(--track); }
                          .task-form input, .task-form select, .task-form button {
                            min-height: 2.75rem;
                            padding: 0.5rem 0.75rem;
                            border: 1px solid var(--line);
                            border-radius: 0.5rem;
                            font: inherit;
                          }
                          .task-form input, .task-form select { width: 100%; min-width: 0; color: var(--ink); }
                          .task-form input[type='date']::-webkit-calendar-picker-indicator,
                          .task-form input[type='datetime-local']::-webkit-calendar-picker-indicator {
                            width: 1.25rem;
                            height: 1.25rem;
                            transform: translateY(-2px);
                            background-image: var(--calendar-icon);
                            background-position: center;
                            background-size: contain;
                            background-repeat: no-repeat;
                            opacity: 1;
                            cursor: pointer;
                          }
                          .task-deadline-inputs { display: flex; flex-wrap: wrap; gap: 0.5rem; }
                          .task-deadline-inputs input { flex: 1 1 8rem; }
                          .task-form button {
                            padding-inline: 1rem;
                            border-color: var(--accent);
                            background: var(--accent);
                            color: var(--accent-foreground);
                            font-weight: 400;
                            cursor: pointer;
                          }
                          .task-form button:hover { background: var(--accent-hover); }
                          .bulk-delete-form { display: flex; flex-wrap: wrap; align-items: center; }
                          .bulk-delete-entry { justify-content: flex-end; margin-top: 24px; }
                          .bulk-delete-form button:disabled { border-color: var(--line); background: var(--track); color: #0000008F; cursor: default; }
                          .task-form.bulk-delete-entry button { color: #fff; }
                          .bulk-delete-confirmation { margin: 1rem 0; padding: 1rem; border: 1px solid var(--line); border-radius: var(--radius); }
                          .task-deadline-heading { grid-column: 1 / -1; display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 0.25rem 0.5rem; }
                          .task-form .clear-deadline { min-height: auto; padding: 0; border: 0; background: transparent; color: var(--accent-dark); font-size: 0.875rem; }
                          .task-form .clear-deadline:hover { background: transparent; text-decoration: underline; }
                          :focus-visible { outline: 2px solid var(--accent); outline-offset: 3px; }
                          .task-list, .category-list {
                            margin: 0;
                            padding: 0;
                            border: 1px solid var(--line);
                            border-radius: var(--radius);
                            list-style: none;
                          }
                          .task-row, .category-row {
                            display: grid;
                            grid-template-columns: minmax(0, 1fr) auto;
                            align-items: center;
                            column-gap: clamp(0.5rem, 2vw, 1rem);
                            padding: 0.625rem 1rem;
                          }
                          .task-row + .task-row, .category-row + .category-row { border-top: 1px solid var(--line); }
                          .category-list { margin-top: 0.75rem; }
                          .category-row { align-items: end; }
                          .category-manager { margin-top: 24px; margin-bottom: 0; }
                          .category-manager > summary, .task-creator > summary, .task-search > summary, .task-settings > summary { color: var(--accent-dark); font-size: 0.875rem; cursor: pointer; }
                          .task-list > .task-row { padding: 0.875rem 1.25rem; }
                          .app-title-editor { margin-inline: -1rem 1rem; }
                          .task-title { overflow-wrap: anywhere; font-weight: 550; }
                          .task-title s { color: var(--muted); font-weight: inherit; text-decoration-color: rgb(227, 0, 0); }
                          .task-category { display: block; margin-top: 0.25rem; color: var(--muted); font-size: 0.875rem; font-weight: 400; }
                          .task-due-date { display: block; margin-top: 0.25rem; color: var(--accent-text); font-size: 0.875rem; font-weight: 400; }
                          .task-due-date[data-urgent='true'] { color: rgb(227, 0, 0); font-weight: 700; }
                          .task-actions { display: flex; gap: 0.375rem; white-space: nowrap; }
                          .task-row > .task-form + .task-actions { align-self: end; margin-bottom: 1rem; }
                          .task-filter-groups { display: flex; flex-wrap: wrap; align-items: center; gap: 0.75rem 2rem; margin-top: 24px; margin-bottom: 16px; }
                          .task-filters { display: flex; flex-wrap: wrap; gap: 0.375rem; }
                          .task-actions a, .task-actions .disabled-action, .task-filters a {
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
                          .task-actions a, .task-actions .disabled-action { font-weight: 400; }
                          .task-actions .disabled-action { color: #0000008F; }
                          .task-actions a.primary-action {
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
                        <main>
                        """; // 一覧ページの見た目と、共通して使う色・余白を定義します。
                String returnUrl = listUrl(filter, sort, keyword, selectedCategory);
                html += "<div class='app-heading'><h1>" + escapedAppTitle + "</h1>"
                        + "<span class='task-actions'><a href='" + escapeHtml(returnUrl + "&editAppTitle=true")
                        + "' aria-label='アプリのタイトルを編集'>編集</a></span></div>";
                if (editingAppTitle) {
                    html += "<div class='task-row app-title-editor'><form class='task-form' method='post' action='/app-title' accept-charset='UTF-8'>"
                            + "<label for='app-title'>Todoの名前</label>"
                            + "<input id='app-title' name='title' value='" + escapedAppTitle + "' required>"
                            + "<input type='hidden' name='filter' value='" + filter + "'>"
                            + "<input type='hidden' name='sort' value='" + sort + "'>"
                            + "<input type='hidden' name='q' value='" + escapeHtml(keyword) + "'>"
                            + "<input type='hidden' name='categoryFilter' value='" + escapeHtml(selectedCategory) + "'>"
                            + "<button type='submit'>保存</button></form><span class='task-actions'>"
                            + "<a href='" + escapeHtml(returnUrl) + "' class='primary-action'>キャンセル</a></span></div>";
                }
                LocalDateTime now = LocalDateTime.now(APP_TIME_ZONE); // 同じ画面内の締切を、日本時間の同じ時点で判定します。
                StringBuilder taskList = new StringBuilder(); // 一覧の表示部分を組み立てます。
                if (todos.isEmpty()) { // ★追加 Todo が0件のときに案内を表示します。
                    taskList.append("<p class='empty-state'>やることは、いまゼロです</p>");
                } else if (visibleTodos.isEmpty()) {
                    taskList.append("<p class='empty-state'>この条件に該当するTodoはありません</p>");
                } else {
                    taskList.append("<ul class='task-list' role='list'>");
                    for (Todo todo : visibleTodos) { // 条件に合う Todo だけを表示します。
                        if (editingId != null && todo.getId() == editingId) {
                            taskList.append("<li class='task-row'><form class='task-form' method='post' action='/edit' accept-charset='UTF-8'>"
                                    + "<label for='edit-title-" + todo.getId() + "'>タイトルを編集</label>"
                                    + "<input id='edit-title-" + todo.getId() + "' name='title' value='" + escapeHtml(todo.getTitle()) + "' required>"
                                    + "<label for='edit-category-" + todo.getId() + "'>カテゴリ（任意）</label>"
                                    + categorySelect("edit-category-" + todo.getId(), todo.getCategory(), categories)
                                    + "<div class='task-deadline-heading'><label for='edit-due-date-" + todo.getId() + "'>締切日時（任意）</label>"
                                    + "<button type='button' class='clear-deadline' aria-label='締切日時を削除' onclick=\"this.form.elements.namedItem('dueDate').value='';this.form.elements.namedItem('dueTime').value='';\">削除</button></div>"
                                    + "<div class='task-deadline-inputs'>"
                                    + "<input id='edit-due-date-" + todo.getId() + "' type='date' name='dueDate' value='"
                                    + (todo.getDueDate() == null ? "" : todo.getDueDate().toString()) + "'>"
                                    + "<input type='time' name='dueTime' step='any' aria-label='締切時刻（任意）' value='"
                                    + (todo.getDueTime() == null ? "" : todo.getDueTime().toString()) + "'></div>"
                                    + "<input type='hidden' name='id' value='" + todo.getId() + "'>"
                                    + "<input type='hidden' name='filter' value='" + filter + "'>"
                                    + "<input type='hidden' name='sort' value='" + sort + "'>"
                                    + "<input type='hidden' name='q' value='" + escapeHtml(keyword) + "'>"
                                    + "<input type='hidden' name='categoryFilter' value='" + escapeHtml(selectedCategory) + "'>"
                                    + "<button type='submit'>保存</button></form><span class='task-actions'>"
                                    + "<a href='" + escapeHtml(returnUrl) + "' class='primary-action'>キャンセル</a></span></li>");
                            continue;
                        }
                        String title = escapeHtml(todo.getTitle()); // 編集後のタイトルも HTML として解釈せず、そのまま表示します。
                        if (todo.isDone()) { // ★変更 完了した Todo かどうかを調べます。
                            title = "<s>" + title + "</s>"; // ★変更 完了した Todo のタイトルに打ち消し線を付けます。
                        } // ★変更 完了かどうかで分ける処理はここまでです。
                        String doneAction = todo.isDone()
                                ? " <span class='disabled-action' role='link' aria-disabled='true'>完了</span>"
                                : " <a href='/done?id=" + todo.getId() + "' class='primary-action'>完了</a>";
                        String dueDateHtml = "";
                        String categoryHtml = todo.getCategory() == null ? ""
                                : "<span class='task-category'>カテゴリ：" + escapeHtml(todo.getCategory()) + "</span>";
                        if (todo.getDueDate() != null) {
                            String date = todo.getDueDate().toString();
                            String dateTime = date;
                            String displayedDateTime = date + " " + (todo.getDueTime() == null ? "--:--" : todo.getDueTime().toString());
                            if (todo.getDueTime() != null) {
                                dateTime += "T" + todo.getDueTime();
                            }
                            dueDateHtml = "<span class='task-due-date' data-urgent='" + isDeadlineUrgent(todo, now)
                                    + "'>締切日時：<time datetime='" + dateTime + "'>" + displayedDateTime + "</time>"
                                    + (isDeadlineOverdue(todo, now) ? "　期限超過" : "") + "</span>";
                        }
                        taskList.append("<li class='task-row'><span class='task-title'>" + title + categoryHtml + dueDateHtml
                                + "</span><span class='task-actions'>"
                                + doneAction
                                + " <a href='" + escapeHtml(returnUrl + "&edit=" + todo.getId()) + "'>編集</a>"
                                + " <a href='/delete?id=" + todo.getId() + "'" + (todo.isDone() ? " class='primary-action'" : "") + ">削除</a></span></li>"); // 削除リンクと一覧の行を閉じます。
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
                String taskCreator = """
                        <dialog id='task-create-dialog' class='task-create-dialog' aria-labelledby='task-create-heading'>
                          <div class='task-create-dialog-heading'>
                            <h2 id='task-create-heading'>新しいタスクを作成</h2>
                            <form method='dialog'><button class='task-create-dialog-close' aria-label='閉じる'>&times;</button></form>
                          </div>
                        """;
                taskCreator += taskAddForm("dialog-todo", categories, true) + "</dialog>";
                String taskControls = "<details class='task-creator'><summary>新しいタスクを作成</summary>"
                        + taskAddForm("accordion-todo", categories, false) + "</details>"
                        + "<details class='task-search'" + (!keyword.isEmpty() || !selectedCategory.isEmpty() || managingCategories ? " open" : "")
                        + "><summary>タスクを検索</summary>"
                        + "<form class='task-form task-controls-form' method='get' action='/' accept-charset='UTF-8' role='search'>"
                        + "<label for='todo-search'>キーワード検索</label>"
                        + "<input id='todo-search' type='search' name='q' value='" + escapeHtml(keyword) + "'>"
                        + "<input type='hidden' name='filter' value='" + filter + "'>"
                        + "<input type='hidden' name='sort' value='" + sort + "'>"
                        + "<input type='hidden' name='category' value='" + escapeHtml(selectedCategory) + "'>"
                        + "<button type='submit'>検索</button></form>";
                taskControls += "<form class='task-form task-controls-form' method='get' action='/' accept-charset='UTF-8'>"
                        + "<label for='todo-category-filter'>カテゴリで絞り込み</label>"
                        + "<select id='todo-category-filter' name='category' onchange='this.form.requestSubmit()'>"
                        + "<option value=''" + (selectedCategory.isEmpty() ? " selected" : "") + ">すべて</option>";
                for (String category : categories) {
                    taskControls += "<option value='" + escapeHtml(category) + "'" + (category.equals(selectedCategory) ? " selected" : "")
                            + ">" + escapeHtml(categoryOptionName(category)) + "</option>";
                }
                taskControls += "</select><input type='hidden' name='filter' value='" + filter + "'>"
                        + "<input type='hidden' name='sort' value='" + sort + "'>"
                        + "<input type='hidden' name='q' value='" + escapeHtml(keyword) + "'>"
                        + "<button type='submit'>絞り込み</button></form>";
                String categoryContext = "<input type='hidden' name='filter' value='" + filter + "'>"
                        + "<input type='hidden' name='sort' value='" + sort + "'>"
                        + "<input type='hidden' name='q' value='" + escapeHtml(keyword) + "'>"
                        + "<input type='hidden' name='categoryFilter' value='" + escapeHtml(selectedCategory) + "'>";
                taskControls += "<form class='task-form task-controls-form' method='post' action='/categories/add' accept-charset='UTF-8'>"
                        + "<label for='new-category'>新しいカテゴリ</label>"
                        + "<input id='new-category' name='name' required>" + categoryContext
                        + "<button type='submit'>追加</button></form>";
                taskControls += "<details class='category-manager'" + (managingCategories ? " open" : "")
                        + "><summary>カテゴリの名前を変更・削除</summary>";
                if (categories.isEmpty()) {
                    taskControls += "<p class='empty-state'>カテゴリはありません</p>";
                } else {
                    taskControls += "<ul class='category-list'>";
                    int categoryIndex = 0;
                    for (String category : categories) {
                        String inputId = "category-name-" + categoryIndex++;
                        taskControls += "<li class='category-row'><form class='task-form' method='post' action='/categories/rename' accept-charset='UTF-8'>"
                                + "<label for='" + inputId + "'>カテゴリ名</label>"
                                + "<input id='" + inputId + "' name='name' value='" + escapeHtml(category) + "' required>"
                                + "<input type='hidden' name='oldName' value='" + escapeHtml(category) + "'>" + categoryContext
                                + "<button type='submit'>変更</button></form>"
                                + "<form class='task-form' method='post' action='/categories/delete' accept-charset='UTF-8'>"
                                + "<input type='hidden' name='name' value='" + escapeHtml(category) + "'>" + categoryContext
                                + "<button type='submit'>削除</button></form></li>";
                    }
                    taskControls += "</ul>";
                }
                taskControls += "</details></details>"
                        + "<details class='task-settings'" + (showingSettings ? " open" : "") + "><summary>設定</summary>"
                        + "<form method='post' action='/theme' accept-charset='UTF-8'>" + categoryContext
                        + "<fieldset class='theme-options'><legend>テーマカラー</legend><div class='theme-swatches'>";
                for (Theme option : THEMES) {
                    boolean selected = option.key().equals(theme.key());
                    taskControls += "<button class='theme-option' type='submit' name='theme' value='" + option.key()
                            + "' aria-pressed='" + selected + "' aria-label='" + option.name() + (selected ? "（選択中）" : "") + "'>"
                            + "<span class='theme-swatch' style='--swatch-color:" + option.color() + "' aria-hidden='true'></span>"
                            + option.name() + "</button>";
                }
                taskControls += "</div></fieldset></form></details>";
                String searchParameter = keyword.isEmpty() ? ""
                        : "&amp;q=" + URLEncoder.encode(keyword, StandardCharsets.UTF_8);
                String categoryParameter = selectedCategory.isEmpty() ? ""
                        : "&amp;category=" + URLEncoder.encode(selectedCategory, StandardCharsets.UTF_8);
                html += "<section aria-labelledby='task-list-heading'><div class='task-list-heading'>"
                        + "<h2 id='task-list-heading'>タスク一覧</h2>"
                        + "<button class='task-add-trigger' type='button' aria-label='新しいタスクを作成' aria-haspopup='dialog' "
                        + "aria-controls='task-create-dialog' onclick=\"document.getElementById('task-create-dialog').showModal()\">"
                        + "<span aria-hidden='true'>+</span></button></div>";
                html += "<div class='task-filter-groups'><nav class='task-filters' aria-label='タスクの表示条件'>"
                        + "<a href='/?filter=pending&amp;sort=" + sort + searchParameter + categoryParameter + "'" + (filter.equals("pending") ? " aria-current='true'" : "") + ">未完了</a>"
                        + "<a href='/?filter=done&amp;sort=" + sort + searchParameter + categoryParameter + "'" + (filter.equals("done") ? " aria-current='true'" : "") + ">完了</a>"
                        + "<a href='/?filter=all&amp;sort=" + sort + searchParameter + categoryParameter + "'" + (filter.equals("all") ? " aria-current='true'" : "") + ">全部</a>"
                        + "</nav>";
                html += "<nav class='task-filters' aria-label='Todoの並び順'>"
                        + "<a href='/?filter=" + filter + "&amp;sort=newest" + searchParameter + categoryParameter + "'" + (sort.equals("newest") ? " aria-current='true'" : "") + ">新しい順</a>"
                        + "<a href='/?filter=" + filter + "&amp;sort=name" + searchParameter + categoryParameter + "'" + (sort.equals("name") ? " aria-current='true'" : "") + ">名前順</a>"
                        + "</nav></div>";
                if (!keyword.isEmpty()) {
                    html += "<p class='progress-count' role='status'>検索結果：" + visibleTodos.size() + "件</p>";
                }
                html += taskList;
                if (confirmingCompletedDeletion && completedCount > 0) {
                    html += "<div id='completed-delete-confirmation' class='bulk-delete-confirmation' role='region' aria-label='完了済みTodoの削除確認'>"
                            + "<p>完了済みのTodo " + completedCount + "件をすべて削除しますか？</p>"
                            + "<p>絞り込み・検索で表示されていない完了済みTodoも削除されます。</p>"
                            + "<form class='task-form bulk-delete-form' method='post' action='/delete-completed' accept-charset='UTF-8'>"
                            + "<input type='hidden' name='confirmed' value='yes'>" + categoryContext
                            + "<button type='submit'>削除する</button><span class='task-actions'>"
                            + "<a href='" + escapeHtml(returnUrl) + "'>キャンセル</a></span></form></div>";
                } else {
                    html += "<form class='task-form bulk-delete-form bulk-delete-entry' method='get' action='/#completed-delete-confirmation' accept-charset='UTF-8'>"
                            + "<input type='hidden' name='confirmDeleteCompleted' value='true'>"
                            + "<input type='hidden' name='filter' value='" + filter + "'>"
                            + "<input type='hidden' name='sort' value='" + sort + "'>"
                            + "<input type='hidden' name='q' value='" + escapeHtml(keyword) + "'>"
                            + "<input type='hidden' name='category' value='" + escapeHtml(selectedCategory) + "'>"
                            + "<button type='submit'" + (completedCount == 0 ? " disabled" : "") + ">完了済を一括削除</button></form>";
                }
                html += taskControls + taskCreator + "</section></main></body></html>";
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

    static String categoryOptionName(String category) {
        return category.equals("すべて") || category.equals("未設定") ? category + "（カテゴリ）" : category;
    }

    static String categorySelect(String id, String selected, TreeSet<String> categories) {
        StringBuilder html = new StringBuilder("<select id='" + id + "' name='category'>");
        html.append("<option value=''" + (selected == null ? " selected" : "") + ">未設定</option>");
        for (String category : categories) {
            html.append("<option value='" + escapeHtml(category) + "'" + (category.equals(selected) ? " selected" : "")
                    + ">" + escapeHtml(categoryOptionName(category)) + "</option>");
        }
        return html.append("</select>").toString();
    }

    static String taskAddForm(String idPrefix, TreeSet<String> categories, boolean autofocus) {
        String titleId = idPrefix + "-title";
        String categoryId = idPrefix + "-category";
        String dueDateId = idPrefix + "-due-date";
        return "<form class='task-form task-controls-form task-add-form' method='post' action='/add' accept-charset='UTF-8'>"
                + "<label for='" + titleId + "'>新しいタスク</label>"
                + "<input id='" + titleId + "' name='todo'" + (autofocus ? " autofocus" : "") + ">"
                + "<label for='" + categoryId + "'>カテゴリ（任意）</label>"
                + categorySelect(categoryId, null, categories)
                + "<label for='" + dueDateId + "'>締切日時（任意）</label>"
                + "<input id='" + dueDateId + "' type='datetime-local' name='dueDate'>"
                + "<button type='submit'>追加</button></form>";
    }

    static void sendCategoryError(HttpExchange exchange, String message) throws IOException {
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(400, body.length);
        exchange.getResponseBody().write(body);
    }

    static boolean changeCategory(Connection database, String oldName, String newName) throws SQLException {
        boolean autoCommit = database.getAutoCommit();
        database.setAutoCommit(false); // カテゴリと所属 Todo の変更を一括で確定します。
        try {
            String sql = newName == null ? "DELETE FROM categories WHERE name = ?"
                    : "UPDATE categories SET name = ? WHERE name = ? "
                            + "AND NOT EXISTS (SELECT 1 FROM categories WHERE name = ? AND name <> ?)";
            try (PreparedStatement change = database.prepareStatement(sql)) {
                if (newName == null) {
                    change.setString(1, oldName);
                } else {
                    change.setString(1, newName);
                    change.setString(2, oldName);
                    change.setString(3, newName);
                    change.setString(4, oldName);
                }
                if (change.executeUpdate() == 0) {
                    database.rollback();
                    return false;
                }
            }
            try (PreparedStatement update = database.prepareStatement("UPDATE todos SET category = ? WHERE category = ?")) {
                update.setString(1, newName); // 削除時は NULL にして、Todo 自体を残します。
                update.setString(2, oldName);
                update.executeUpdate();
            }
            database.commit();
            return true;
        } catch (SQLException | RuntimeException e) {
            database.rollback();
            throw e;
        } finally {
            database.setAutoCommit(autoCommit);
        }
    }

    static boolean isDeadlineOverdue(Todo todo, LocalDateTime now) {
        if (todo.isDone() || todo.getDueDate() == null) {
            return false;
        }
        if (todo.getDueTime() == null) {
            return todo.getDueDate().isBefore(now.toLocalDate());
        }
        return LocalDateTime.of(todo.getDueDate(), todo.getDueTime()).isBefore(now);
    }

    static boolean isDeadlineUrgent(Todo todo, LocalDateTime now) {
        if (todo.getDueDate() == null) {
            return false;
        }
        if (todo.getDueTime() == null) {
            return !todo.getDueDate().isAfter(now.toLocalDate().plusDays(3));
        }
        LocalDateTime deadline = LocalDateTime.of(todo.getDueDate(), todo.getDueTime());
        return !deadline.isAfter(now.plusDays(3)); // 72 時間以内と期限切れを赤で表示します。
    }

    static void setDeadline(Todo todo, Map<String, String> parameters) {
        String dateValue = parameters.getOrDefault("dueDate", "");
        String timeValue = parameters.getOrDefault("dueTime", "");
        LocalDate dueDate = null;
        LocalTime dueTime = null;
        if (!dateValue.isEmpty()) {
            if (dateValue.contains("T")) {
                LocalDateTime dateTime = LocalDateTime.parse(dateValue); // 追加フォームの日時入力も同じ方法で検証します。
                dueDate = dateTime.toLocalDate();
                dueTime = dateTime.toLocalTime();
            } else {
                dueDate = LocalDate.parse(dateValue);
            }
        }
        if (!timeValue.isEmpty()) {
            if (dueDate == null) {
                throw new DateTimeParseException("時刻を設定するには日付が必要です", timeValue, 0);
            }
            dueTime = LocalTime.parse(timeValue);
        }
        todo.setDueDateTime(dueDate, dueTime); // 両方空欄なら解除し、日付だけなら時刻を補わず保持します。
    }

    static void sendInvalidDeadline(HttpExchange exchange) throws IOException {
        byte[] error = "締切日時は正しい日付と時刻で入力してください".getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(400, error.length);
        exchange.getResponseBody().write(error);
    }

    static Map<String, String> parseForm(String body) {
        Map<String, String> parameters = new HashMap<>();
        for (String parameter : body.split("&")) {
            String[] pair = parameter.split("=", 2);
            if (pair.length == 2) {
                parameters.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                        URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
            }
        }
        return parameters;
    }

    static String listUrl(String filter, String sort, String keyword) {
        if (!filter.equals("pending") && !filter.equals("done")) {
            filter = "all";
        }
        if (!sort.equals("name")) {
            sort = "newest";
        }
        return "/?filter=" + filter + "&sort=" + sort + "&q=" + URLEncoder.encode(keyword, StandardCharsets.UTF_8);
    }

    static String listUrl(String filter, String sort, String keyword, String category) {
        String url = listUrl(filter, sort, keyword);
        return category.isEmpty() ? url : url + "&category=" + URLEncoder.encode(category, StandardCharsets.UTF_8);
    }

    static String escapeHtml(String text) { // タイトルや検索キーワードを HTML 上に安全に表示します。
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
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

    static Theme findTheme(String key) {
        for (Theme theme : THEMES) {
            if (theme.key().equals(key)) {
                return theme;
            }
        }
        return null;
    }

    static Theme readTheme(Connection database) throws SQLException {
        try (Statement select = database.createStatement();
             ResultSet result = select.executeQuery("SELECT value FROM app_settings WHERE key = 'theme'")) {
            Theme theme = result.next() ? findTheme(result.getString("value")) : null;
            return theme == null ? THEMES.get(0) : theme;
        }
    }

    static String themeVariables(Theme theme) {
        StringBuilder css = new StringBuilder("--accent:").append(theme.color()).append(';');
        boolean orange = theme.key().equals("orange");
        css.append("--accent-dark:").append(orange ? "#A84D00" : themeColor("#0066CC", theme, true)).append(';');
        css.append("--accent-text:").append(orange ? "var(--accent-dark)" : "var(--accent)").append(';');
        css.append("--accent-foreground:").append(orange ? "var(--ink)" : "#fff").append(';');
        css.append("--accent-hover:").append(orange ? "#F57C00" : "var(--accent-dark)").append(';');
        String backgroundBase = backgroundColor(THEMES.get(0).color(), theme, true);
        css.append("--background-base:").append(backgroundBase).append(';');
        String highlight = "rgb(255 255 255 / 0.31)";
        if (orange || theme.key().equals("red") || theme.key().equals("green")) {
            // 白によるくすみを避け、背景と同じ色相・彩度の明るい色を重ねます。
            highlight = transparentColor(hslColor(hsl(theme.color())[0], 1,
                    Math.min(orange ? 0.75 : 0.5, hsl(backgroundBase)[2] + 0.12)), "0.31");
        }
        css.append("--background-highlight:").append(highlight).append(';');
        String[][] colors = {
                {"accent-border", "#CCE3F9"}, {"line", "#D9DCE6"}, {"surface", "#F2F8FE"}, {"track", "#E0EEFC"},
                {"wave-1-start", "#B3D9FC"}, {"wave-1-middle", "#75BAF7"}, {"wave-1-end", "#4A9FF0"},
                {"wave-2-start", "#79BAF6"}, {"wave-2-middle", "#3B91E6"}, {"wave-2-end", "#1970CE"},
                {"wave-3-start", "#4CA4F0"}, {"wave-3-middle", "#2873CD"}, {"wave-3-end", "#104B9A"}
        };
        for (String[] color : colors) {
            css.append("--").append(color[0]).append(':')
                    .append(color[0].startsWith("wave-") ? backgroundColor(color[1], theme, false) : themeColor(color[1], theme, false)).append(';');
        }
        css.append("--background-shade:").append(transparentColor(backgroundColor("#08367D", theme, false), "0.24")).append(';');
        css.append("--card-shadow:").append(transparentColor(themeColor("#1D2132", theme, false), "0.07")).append(';');
        String icon = Base64.getEncoder().encodeToString(CALENDAR_ICON_SVG.replace("THEME_COLOR", theme.color()).getBytes(StandardCharsets.UTF_8));
        css.append("--calendar-icon:url('data:image/svg+xml;base64,").append(icon).append("');");
        return css.toString();
    }

    static String transparentColor(String hex, String opacity) {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        return "rgb(" + (rgb >> 16) + " " + ((rgb >> 8) & 255) + " " + (rgb & 255) + " / " + opacity + ")";
    }

    static String themeColor(String original, Theme theme, boolean adjustLightness) {
        return themeColor(original, theme, adjustLightness, 0);
    }

    static String backgroundColor(String original, Theme theme, boolean matchBaseLightness) {
        boolean orange = theme.key().equals("orange");
        boolean green = theme.key().equals("green");
        double lift = orange || green ? 0.10 : 0;
        String hex = themeColor(original, theme, matchBaseLightness, lift);
        if (!orange && !green && !theme.key().equals("red")) {
            return hex;
        }
        double[] color = hsl(hex);
        if (orange) {
            // 暗い茶色と白っぽさを抑え、明るく鮮やかなオレンジで統一します。
            double lightness = 0.5 + Math.max(0, color[2] - 0.5) * 0.80;
            return hslColor(hsl(theme.color())[0], 1, lightness);
        }
        // 赤・緑は色相・彩度を揃え、くすみを避けながらウェーブの明暗差を抑えます。
        double center = hsl(theme.color())[2] + lift;
        double lightnessScale = green ? 0.15 : 0.40;
        return hslColor(hsl(theme.color())[0], 1, center + (color[2] - center) * lightnessScale);
    }

    static String themeColor(String original, Theme theme, boolean adjustLightness, double lightnessLift) {
        if (theme.key().equals("blue")) {
            return original; // 初期の青は、既存の配色をそのまま使用します。
        }
        double[] color = hsl(original);
        double[] blue = hsl(THEMES.get(0).color());
        double[] selected = hsl(theme.color());
        double hue = (color[0] + selected[0] - blue[0] + 360) % 360;
        // オレンジと緑の背景は同じ量だけ明るくし、グラデーション内の明度差を保ちます。
        double lightness = Math.max(0, Math.min(1, color[2] + (adjustLightness ? selected[2] - blue[2] : 0) + lightnessLift));
        return hslColor(hue, color[1], lightness);
    }

    static String hslColor(double hue, double saturation, double lightness) {
        double chroma = (1 - Math.abs(2 * lightness - 1)) * saturation;
        double x = chroma * (1 - Math.abs((hue / 60) % 2 - 1));
        double offset = lightness - chroma / 2;
        double[] rgb = switch ((int) (hue / 60)) {
            case 0 -> new double[] {chroma, x, 0};
            case 1 -> new double[] {x, chroma, 0};
            case 2 -> new double[] {0, chroma, x};
            case 3 -> new double[] {0, x, chroma};
            case 4 -> new double[] {x, 0, chroma};
            default -> new double[] {chroma, 0, x};
        };
        return String.format("#%02X%02X%02X", Math.round((rgb[0] + offset) * 255),
                Math.round((rgb[1] + offset) * 255), Math.round((rgb[2] + offset) * 255));
    }

    static double[] hsl(String hex) {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        double r = (rgb >> 16) / 255.0;
        double g = ((rgb >> 8) & 255) / 255.0;
        double b = (rgb & 255) / 255.0;
        double max = Math.max(r, Math.max(g, b));
        double min = Math.min(r, Math.min(g, b));
        double lightness = (max + min) / 2;
        double delta = max - min;
        if (delta == 0) {
            return new double[] {0, 0, lightness};
        }
        double hue = max == r ? (g - b) / delta : max == g ? (b - r) / delta + 2 : (r - g) / delta + 4;
        return new double[] {(hue * 60 + 360) % 360, delta / (1 - Math.abs(2 * lightness - 1)), lightness};
    }

    static String readAppTitle(Connection database) throws SQLException {
        try (Statement select = database.createStatement();
             ResultSet result = select.executeQuery("SELECT value FROM app_settings WHERE key = 'title'")) {
            return result.next() ? result.getString("value") : DEFAULT_APP_TITLE;
        }
    }

    static TreeSet<String> readCategories(Connection database) throws SQLException {
        TreeSet<String> categories = new TreeSet<>();
        try (Statement select = database.createStatement();
             ResultSet rows = select.executeQuery("SELECT name FROM categories")) {
            while (rows.next()) {
                categories.add(rows.getString("name"));
            }
        }
        return categories;
    }

    static List<Todo> readTodos(Connection database) throws SQLException {
        List<Todo> todos = new ArrayList<>();
        try (Statement select = database.createStatement();
             ResultSet rows = select.executeQuery("SELECT id, title, done, created_at, due_date, due_time, category FROM todos ORDER BY id")) {
            while (rows.next()) {
                String dueDate = rows.getString("due_date");
                String dueTime = rows.getString("due_time");
                Todo todo = new Todo(rows.getLong("id"), rows.getString("title"), rows.getLong("created_at"),
                        dueDate == null ? null : LocalDate.parse(dueDate), dueTime == null ? null : LocalTime.parse(dueTime));
                todo.setDone(rows.getBoolean("done"));
                todo.setCategory(rows.getString("category"));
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
                                + "done INTEGER NOT NULL DEFAULT 0 CHECK (done IN (0, 1)), "
                                + "created_at INTEGER NOT NULL DEFAULT 0, "
                                + "due_date TEXT, due_time TEXT, category TEXT)");
                setup.executeUpdate("CREATE TABLE IF NOT EXISTS app_settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)");
                setup.executeUpdate("CREATE TABLE IF NOT EXISTS categories (name TEXT PRIMARY KEY NOT NULL)");
                try (PreparedStatement defaults = database.prepareStatement(
                        "INSERT INTO app_settings (key, value) VALUES ('title', ?) ON CONFLICT(key) DO NOTHING")) {
                    defaults.setString(1, DEFAULT_APP_TITLE); // 再起動時は、保存済みのタイトルを上書きしません。
                    defaults.executeUpdate();
                }
                try (PreparedStatement defaults = database.prepareStatement(
                        "INSERT INTO app_settings (key, value) VALUES ('theme', ?) ON CONFLICT(key) DO NOTHING")) {
                    defaults.setString(1, THEMES.get(0).key());
                    defaults.executeUpdate();
                }
                int version;
                try (ResultSet result = setup.executeQuery("PRAGMA user_version")) {
                    result.next();
                    version = result.getInt(1);
                }
                if (version < 2) {
                    boolean hasCreatedAt = false;
                    try (ResultSet columns = setup.executeQuery("PRAGMA table_info(todos)")) {
                        while (columns.next()) {
                            if (columns.getString("name").equals("created_at")) {
                                hasCreatedAt = true;
                            }
                        }
                    }
                    if (!hasCreatedAt) {
                        // 旧データのタイトル・完了状態・ID を保ち、日時不明は 0 として扱います。
                        setup.executeUpdate("ALTER TABLE todos ADD COLUMN created_at INTEGER NOT NULL DEFAULT 0");
                    }
                }
                if (version < 3) {
                    boolean hasDueDate = false;
                    try (ResultSet columns = setup.executeQuery("PRAGMA table_info(todos)")) {
                        while (columns.next()) {
                            if (columns.getString("name").equals("due_date")) {
                                hasDueDate = true;
                            }
                        }
                    }
                    if (!hasDueDate) {
                        setup.executeUpdate("ALTER TABLE todos ADD COLUMN due_date TEXT"); // 既存 Todo は未設定（NULL）のまま保持します。
                    }
                }
                if (version < 4) {
                    boolean hasDueTime = false;
                    try (ResultSet columns = setup.executeQuery("PRAGMA table_info(todos)")) {
                        while (columns.next()) {
                            if (columns.getString("name").equals("due_time")) {
                                hasDueTime = true;
                            }
                        }
                    }
                    if (!hasDueTime) {
                        setup.executeUpdate("ALTER TABLE todos ADD COLUMN due_time TEXT"); // 既存の日付に時刻を補わず保持します。
                    }
                }
                if (version < 5) {
                    boolean hasCategory = false;
                    try (ResultSet columns = setup.executeQuery("PRAGMA table_info(todos)")) {
                        while (columns.next()) {
                            if (columns.getString("name").equals("category")) {
                                hasCategory = true;
                            }
                        }
                    }
                    if (!hasCategory) {
                        setup.executeUpdate("ALTER TABLE todos ADD COLUMN category TEXT"); // 既存 Todo はカテゴリ未設定で保持します。
                    }
                }
                if (version == 0) {
                    importCsv(database);
                }
                if (version < 6) {
                    try (PreparedStatement defaults = database.prepareStatement(
                            "INSERT INTO categories (name) VALUES (?) ON CONFLICT(name) DO NOTHING")) {
                        for (String name : List.of("仕事", "学習", "プライベート")) {
                            defaults.setString(1, name);
                            defaults.executeUpdate();
                        }
                    }
                    setup.executeUpdate("INSERT OR IGNORE INTO categories (name) "
                            + "SELECT DISTINCT category FROM todos WHERE category IS NOT NULL AND category <> ''");
                    setup.executeUpdate("PRAGMA user_version = 6"); // 初期カテゴリはこの移行時だけ登録し、再起動で復活させません。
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
    private String title; // 編集時に新しい内容へ置き換えます。
    private final long createdAt; // SQLite に保存された登録日時（ミリ秒）です。旧データは 0 です。
    private LocalDate dueDate; // 締切日です。未設定の場合は null です。
    private LocalTime dueTime; // 締切時刻です。未設定の場合は null です。
    private String category; // カテゴリは任意で、未設定の場合は null です。
    private boolean done; // ★変更 終わったかどうかを持ちます。

    Todo(long id, String title, long createdAt) { // 保存された番号・内容・登録日時を受け取ります。
        this(id, title, createdAt, null);
    }

    Todo(long id, String title, long createdAt, LocalDate dueDate) {
        this(id, title, createdAt, dueDate, null);
    }

    Todo(long id, String title, long createdAt, LocalDate dueDate, LocalTime dueTime) {
        this.id = id; // ★変更 受け取った番号を覚えます。
        this.title = title; // ★変更 受け取った内容を覚えます。
        this.createdAt = createdAt;
        this.dueDate = dueDate;
        this.dueTime = dueTime;
        this.done = false; // ★変更 新しい Todo は未完了から始めます。
    } // ★変更 Todo を作るときの準備はここまでです。

    long getId() { // ★変更 番号を読み出す処理です。
        return id; // ★変更 覚えている番号を返します。
    } // ★変更 番号を読み出す処理はここまでです。

    String getTitle() { // ★変更 やることの内容を読み出す処理です。
        return title; // ★変更 覚えている内容を返します。
    } // ★変更 内容を読み出す処理はここまでです。

    void setTitle(String title) {
        this.title = title;
    }

    long getCreatedAt() {
        return createdAt;
    }

    LocalDate getDueDate() {
        return dueDate;
    }

    LocalTime getDueTime() {
        return dueTime;
    }

    void setDueDateTime(LocalDate dueDate, LocalTime dueTime) {
        this.dueDate = dueDate;
        this.dueTime = dueTime;
    }

    String getCategory() {
        return category;
    }

    void setCategory(String category) {
        String value = category == null ? "" : category.strip();
        this.category = value.isEmpty() ? null : value;
    }

    boolean isDone() { // ★変更 終わったかどうかを読み出す処理です。
        return done; // ★変更 終わったかどうかを返します。
    } // ★変更 完了状態を読み出す処理はここまでです。

    void setDone(boolean done) { // ★変更 終わったかどうかを書き換える処理です。
        this.done = done; // ★変更 受け取った値で書き換えます。
    } // ★変更 完了状態を書き換える処理はここまでです。
} // ★変更 Todo の定義はここまでです。
