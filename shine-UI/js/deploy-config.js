// Конфиг по умолчанию для конкретного деплоя UI.
// Перед выкладкой на другой хост можно поменять этот файл без правки логики приложения.

export const defaultServerLogin = 'shineupme';
export const defaultServerAddress = 'shineup.me';
export const defaultServerHttp = `https://${defaultServerAddress}`;
export const defaultServerWs = `wss://${defaultServerAddress}/ws`;
export const defaultSolanaCluster = 'mainnet-beta';
export const defaultSolanaEndpoint = `${defaultServerHttp}/solana-rpc`;

// Devnet ONLY: optional 6-decimal SPL test token representing USDT for UI/transfer tests.
// Do not use this in Mainnet; official USDT mint is pinned by solana-usdt-service.js.
export const devnetTestUsdtMint = '';
