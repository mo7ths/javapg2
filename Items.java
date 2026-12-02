public class Items { // Itemsというクラス（処理をまとめる入れ物）を作ります。
    public static void main(String[] args) { // 実行すると、ここから処理が始まります。
        String[] todos = { "牛乳を買う", "", "パンを買う", "掃除をする" }; // 配列（複数の値をまとめて持つもの）todosに、Todoを入れます。
        boolean[] done = { true, false, false, false }; // 【追加】boolean（trueかfalseを入れるもの）の配列（複数の値をまとめたもの）で、trueを「済み」とします。
        for (int i = 0; i < todos.length; i++) { // iを0から始め、todos.length（Todoの件数）より小さい間、1ずつ増やして繰り返します。
            if (!todos[i].isEmpty()) { // isEmpty()で空かを調べ、!で結果を逆にして、空でない場合だけ処理します。
                if (done[i]) { // 【追加】i番目がtrue（済み）の場合は、次の行を実行します。
                    System.out.println("<li>[済]" + todos[i] + "</li>"); // 【追加】済んだTodoに[済]を付けて、1行出力します。
                } else { // 【追加】false（まだ済んでいない）の場合は、次の行を実行します。
                    System.out.println("<li>" + todos[i] + "</li>"); // i番目のTodoを<li>と</li>で囲み、1行出力します。先頭は0番目です。
                } // 【追加】済んだかどうかで処理を分ける部分はここまでです。
            } // 空でない場合の処理はここまでです。
        } // 繰り返す処理はここまでです。
    } // 実行時に始まる処理はここまでです。
} // Itemsの内容はここまでです。
