# まず動かす手順

この初期版は、Windows側のAgentとスマホのブラウザーで動くモバイル向け画面です。Android用APKはまだ作成していません。

## Windows

1. .NET 10 SDKをインストールします。
2. このリポジトリのフォルダーでPowerShellを開き、次を実行します。

   ```powershell
   .\scripts\Start-Agent.ps1
   ```

3. 最初に表示されるアクセストークンを控えます。Agentはログイン中のWindowsユーザー権限で動きます。
4. 管理者PowerShellで、必要に応じてファイアウォール規則を追加します。

   ```powershell
   .\scripts\Configure-Firewall.ps1
   ```

   ルールは家のPrivateネットワークとTailscaleインターフェースに限定されます。ルーターのポート転送は作らないでください。

5. Windowsの`ipconfig`からWi-FiのIPv4アドレスを確認し、Tailscale CLIの`tailscale ip -4`からTailscale IPv4を確認します。

## Android

1. 家ではスマホを同じWi-Fiに接続し、Chromeで`http://<WindowsのWi-Fi IPv4>:5187`を開きます。
2. 外出先ではAndroidのTailscaleをオンにして、`http://<WindowsのTailscale IPv4>:5187`を開きます。
3. 接続設定に両方のアドレスとWindows側に表示されたアクセストークンを保存します。自動モードはWi-Fiアドレスを先に試します。

Windowsの権限がないシステムフォルダーは開けません。管理者としてAgentを実行しない限り、アクセスできる範囲はWindowsユーザーの権限に従います。ファイルの移動・名前変更・フォルダー作成は即時に反映されます。

この初期版はHTTPを使うため、信頼できる自宅Wi-FiとTailscale上だけで使用してください。Androidのネイティブアプリ、HTTPSのWi-Fi接続、削除（ごみ箱経由）、PC起動(WoL)は今後の段階です。シャットダウンは設定パネルから実行できます。APKはダウンロードされ、Android側でインストール確認が必要です。代表的な実行・ゲーム形式はスマホからの取得を拒否しますが、形式の判定は拡張子ベースです。
