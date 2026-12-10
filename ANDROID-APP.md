# Android Multi IP BR — versão Android nativa

Esta branch adiciona a base de um APK Android que abre a interface publicada em:
https://android-multi-ip-br.vercel.app/

## Compilação
O GitHub Actions executa `gradle assembleDebug` e publica o APK como artefato do workflow.

## Estado atual
- APK Android de teste: estrutura inicial.
- Interface: carregada do painel web existente.
- VPN: ainda não implementada.
- Perfis Android independentes: ainda não implementados.

A conexão VPN real exige integração posterior com um serviço/provedor e configuração de túnel. Este APK inicial não altera nem simula o IP do aparelho.
