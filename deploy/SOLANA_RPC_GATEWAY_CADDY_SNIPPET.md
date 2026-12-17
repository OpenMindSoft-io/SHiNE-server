# Caddy: проксирование SolanaRpcGateway

Добавьте перед общим `handle` с UI / SPA в **каждый** site block SHiNE:

```caddyfile
@solana_rpc path /solana-rpc
handle @solana_rpc {
    reverse_proxy 127.0.0.1:7070
}
```

Замените 7070 портом локального Java-сервера.

Далее: `caddy validate --config /etc/caddy/Caddyfile`, перезагрузите Caddy и проверьте `POST https://<ваш-сервер>/solana-rpc` с JSON-RPC `getVersion`.
