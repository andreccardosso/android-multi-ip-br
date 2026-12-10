# Android Multi IP BR

Protótipo inicial de interface PWA para celular, com visual preto e vermelho gamer.

## Publicação

O projeto é estático. Pode ser publicado pelo GitHub Pages ou Vercel. Depois de publicado em HTTPS, abra o endereço no Chrome do Android e use **Instalar app** ou **Adicionar à tela inicial**.

## O que esta versão faz

- Mostra a interface de dois perfis demonstrativos.
- Permite selecionar um arquivo APK para exibir seu nome.
- Apresenta áreas preparadas para integração VPN e diagnóstico.

## O que ainda NÃO faz

- Não cria instâncias ou máquinas virtuais Android.
- Não instala APK automaticamente. A instalação real depende do instalador do Android e da confirmação do usuário.
- Não estabelece conexão VPN, não fornece servidores VPN e não altera o IP público.
- A consulta de IP ainda não está implementada.

## Próximas etapas

1. Validar a interface no Xiaomi 12C / Android 14.
2. Desenvolver um aplicativo Android nativo para integração segura com o serviço VPN do Android.
3. Integrar um provedor VPN real, com configuração e autorização do usuário.
4. Avaliar separadamente a viabilidade de virtualização Android no aparelho.

**Importante:** o painel é apenas uma interface inicial. Não use como se já estivesse oferecendo troca de IP ou isolamento real entre ambientes.