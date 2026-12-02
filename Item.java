public class Item { // Itemという名前のクラス（コードをまとめる枠）を作ります
    public static void main(String[] args) { // mainメソッド（実行時に最初に動く処理）を始めます
        String title = "牛乳を買う"; // titleというString型（文字列）の変数に文字を入れます
        String html = "<li>" + title + "</li>"; // +で文字列をつなぎ、1行分のHTML文字列を作ります
        System.out.println(html); // 作った文字列を標準出力（通常はターミナル）に1行表示します
    } // mainメソッドの終わりです
} // Itemクラスの終わりです