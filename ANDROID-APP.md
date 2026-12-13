# Android Multi IP BR: como publicar

## Uma vez só: chave de assinatura

No GitHub: Settings > Secrets and variables > Actions > New repository secret.

- `KEYSTORE_BASE64`: chave em base64
- `KEYSTORE_PASSWORD`: senha da chave

Guarde uma cópia da chave fora do GitHub. Sem ela não dá para atualizar o app instalado.
Nunca grave a chave no repositório.

## Gerar o APK

Actions > Build Android APK > Run workflow. Baixe `android-multi-ip-br-release`.
Se o nome tiver `TESTE-chave-temporaria`, os secrets não foram encontrados.

## Instalar e distribuir

Envie o APK e permita "instalar apps desconhecidos". A distribuição é direta:
o motor virtual exige targetSdk 33, abaixo do aceito pela Play Store.

Quem tiver a versão de debug precisa desinstalar antes (a assinatura é diferente).

## Testar no aparelho antes de divulgar

- [ ] O app abre e mostra o painel
- [ ] Importar um .conf e conectar a VPN; o IP público muda
- [ ] Clonar um app no ANDROID 01 e abrir
- [ ] Repetir no ANDROID 02
- [ ] Instalar o teste de VPN nos dois espaços
- [ ] Importar um app com Split APKs
- [ ] Fechar e reabrir o app

## Limitações

- Os dois espaços usam o mesmo IP.
- Apps só 32 bits não funcionam em aparelhos 64 bits.
- O motor VirtualApp_16 se declara instável. Confira a licença antes de uso comercial.
