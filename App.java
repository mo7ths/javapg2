import com.sun.net.httpserver.HttpServer; // Webサーバー（ブラウザの要求に返事をする仕組み）の機能を使います。
import java.net.InetSocketAddress; // ポート番号（通信の窓口の番号）を指定する機能を使います。
public class App { // App という名前でプログラムをまとめます。
    public static void main(String[] args) throws Exception { // ここから実行し、問題が起きたら、この処理を動かした側へ伝えます。
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0); // 8080番のポート（通信の窓口）で待ち受ける準備をします。
        server.createContext("/", exchange -> { // 「/」へのアクセス（ブラウザからの要求）を受けたときの処理を直接書きます。
            String path = exchange.getRequestURI().getPath(); // 【追加ここから】パス（アクセス先の道すじ）を取り出します。
            String message; // 返す文字を入れる変数（値を入れておく場所）を先に用意します。
            if (path.equals("/hello")) { // パスが「/hello」と同じか調べます。
                message = "こんにちは！";
            } else if (path.equals("/bye")) { // それ以外なら、パスが「/bye」と同じか調べます。
                message = "さようなら！";
            } else if (path.equals("/menu")) { // それ以外なら、パスが「/menu」と同じか調べます。
                message = "今日の定食はカレー";
            } else { // どちらにも当てはまらない場合です。
                message = "ページが見つかりません";
            } // 【追加ここまで】
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8"); // 通常の文字として返すことと、UTF-8（日本語も扱える文字の表し方）をブラウザに伝えます。
            byte[] body = message.getBytes("UTF-8"); // 文字をUTF-8（日本語も扱える文字の表し方）のバイト列（送信用の数値の並び）に変えます。
            exchange.sendResponseHeaders(200, body.length); // 200（成功を表す番号）と、送るデータの長さを伝えます。
            exchange.getResponseBody().write(body); // 用意したデータをブラウザへ送ります。
            exchange.getResponseBody().close(); // 返事を書き込むための出口を閉じます。
        }); // 「/」へのアクセス（ブラウザからの要求）を処理する部分はここまでです。
        server.start(); // Webサーバー（ブラウザの要求に返事をする仕組み）を起動し、待ち受けを始めます。
        System.out.println("サーバー起動: http://localhost:8080 （止めるときは Ctrl+C）"); // 起動したことを、この日本語のまま表示します。
    } // 実行の開始部分はここまでです。
} // App のプログラムはここまでです。
