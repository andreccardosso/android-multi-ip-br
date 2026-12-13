# Android Multi IP BR

App Android nativo com dois espaços virtuais (ANDROID 01 e ANDROID 02) e VPN WireGuard.

## O que o app faz

- Clona apps instalados ou importa APKs para cada espaço.
- Abre um link dentro do espaço escolhido, com a opção "Abrir com".
- Instala no espaço o APK que um app clonado pede para instalar.
- Conecta um perfil WireGuard que você importa.

## Limites

- A VPN é uma só para o aparelho: os dois espaços usam o mesmo IP ao mesmo tempo.
- O app não fornece servidores VPN.
- Apps só 32 bits não abrem em aparelhos 64 bits.
- O arquivo baixado pode ficar na pasta Downloads do celular.
- Alguns apps (inclusive navegadores e o WhatsApp) podem não funcionar ou recusar o ambiente virtual.

## Roteiro de teste no celular (ainda não executado)

1. Instalar o APK e conectar a VPN.
2. No ANDROID 01, instalar o teste de VPN e conferir o IP.
3. Clonar um navegador para o ANDROID 01.
4. Usar "Abrir link neste espaço".
5. Baixar um APK confiável e conferir que ele aparece só no espaço, não no celular.

## Compilação

O GitHub Actions gera o APK (workflow "Build Android APK"). Sem os secrets de assinatura, o APK usa chave temporária.
