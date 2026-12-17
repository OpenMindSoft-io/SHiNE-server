# Проверка регистрации

Запускайте из `shine-solana/shine` в составе репозитория сервера. Для тестов не нужны кошелёк, RPC и развёртывание программы.

```sh
node --test tests/*.test.mjs
cargo test --locked -p shine_users --test registration_vectors
java tests/java/RegistrationVectorsCheck.java
```

- `registration-decoder.test.mjs` и `namespace-price.test.mjs` проверяют чтение платных и бесплатных пространств имён и цену регистрации. Программа создаёт Namespace 1.1 и продолжает читать 1.0.
- `user-pda.test.mjs` проверяет сериализацию и разбор [User PDA 1.0](../doc/formats/shine-user-pda-format-v.1.0.md) в клиенте.
- `registration-vectors.test.mjs`, `registration_vectors.rs` и `RegistrationVectorsCheck.java` сверяют результаты с примерами из `fixtures/registration.json` и `fixtures/registration.properties`. Тестовые ключи нельзя использовать для реальных аккаунтов.

[Регистрация на сервере и в клиенте](../../../docs/registration/README.md)
