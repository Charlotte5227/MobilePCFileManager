# クイックスタート

## Windows Agent

1. Windows PCに.NET 10 SDKを入れます。
2. リポジトリのフォルダーでPowerShellを開き、次を実行します。

   ```powershell
   .\scripts\Start-Agent.ps1
   ```

3. 起動時に表示されるアクセストークンを控えます。Agentはログイン中のWindowsユーザー権限で動作します。
4. 管理者PowerShellで必要なファイアウォール規則を追加します。

   ```powershell
   .\scripts\Configure-Firewall.ps1
   ```

   家のPrivateネットワークとTailscaleインターフェースに限定してTCP 5187を許可します。ファイル管理Agentに対するルーターのポート転送は作らないでください。

5. `ipconfig`からWi-Fi IPv4アドレスを、`tailscale ip -4`からTailscale IPv4アドレスを確認します。
6. Agentをログイン後に自動起動する場合は、通常のPowerShellで次を実行します（昇格しません）。

   ```powershell
   .\scripts\Register-AgentStartup.ps1
   ```

   Agentは現在のユーザーがWindowsにサインインした後に起動します。サインイン画面のままではファイル操作できません。解除は`-Remove`を付けて実行します。

## Androidアプリのインストール

1. GitHubのActionsで`Build Android APK`の成功した実行を開きます。
2. `mobile-pc-file-manager-debug-apk` artifactをダウンロードして展開し、`app-debug.apk`をAndroidへ移してインストールします。初回は「この提供元のアプリを許可」が必要です。
3. アプリの設定にWi-Fiアドレス、Tailscaleアドレス、Windows Agentのアクセストークンを登録します。ファイル接続はWi-Fiを優先し、接続に失敗したらTailscaleを試します。
4. 外出先ではAndroidのTailscaleをオンにします。

APKファイルを開くとAndroidのパッケージインストーラーへ渡します。必要に応じて、Mobile PC File Managerからの「不明なアプリのインストール」を許可してください。

## Wake-on-LAN

アプリ設定にPCの有線LAN MACアドレス、家のLANブロードキャスト（例: `192.168.1.255`）、DDNSまたは外部IPv4、ルーターで転送済みの外部UDPポートを登録します。

- 「家のWi-Fiで起動信号」はLANブロードキャストへUDP 9で送ります。
- 「外出先から起動信号」はDDNS/IPv4へ指定UDPポートで送ります。ルーター側でそのポートをPCのWoL宛先へ転送してください。

WoL信号は認証なしのUDP Magic Packetです。送信成功は起動完了を保証しません。PCが起動した後、TailscaleとWindows Agentが利用可能になってからファイル操作できます。外出先ではスマホのモバイル通信など、自宅Wi-Fi以外から試してください。

## ファイル範囲と制限

アプリは全マウント済みドライブを一覧にしますが、読み書きはWindowsでログイン中のユーザーに許可された範囲だけです。管理者権限が必要なシステムフォルダーへアクセスするためにAgentを昇格させないでください。

ファイル管理APIはHTTPを使います。ローカルWi-Fi上の通信はTLS暗号化されていないため、信頼できる自宅Wi-Fiだけで使用してください。Tailscale経由の通信はTailscaleで暗号化されます。Androidで開けない代表的な実行・ゲーム形式は拒否しますが、判定は拡張子ベースです。削除機能はまだありません。
