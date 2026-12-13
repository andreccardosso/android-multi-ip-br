# Integração do motor Android virtual

## Estado desta etapa

- Branch de trabalho: `virtual-engine-integration`.
- Base preservada: versão 23, commit `d71c22fe206280c911296e559d033349f25d370c`.
- Motor em avaliação: `f0restw0w/VirtualApp_16`.
- Código-fonte do motor fixado no commit `b3c634ad7941765df3da84a207aca94b7861afae`.
- Foi adicionado um workflow separado para compilar o APK de referência do motor com JDK 17, Android API 34 e NDK 21.4.7075529.
- O workflow principal do Android Multi IP BR continua compilando o aplicativo hospedeiro nesta branch.

## Por que ainda não foi embutido no APK principal

O VirtualApp não é uma dependência Java simples: ele contém um módulo Android Library, código JNI/C++ que gera `libva++.so`, redirecionamento de arquivos e interceptação de serviços do Android. O projeto usa Gradle 7.5/AGP 7.4.2, enquanto o Android Multi IP BR usa Kotlin DSL e AGP 8.7.3. É necessário validar o artefato nativo e a compatibilidade de dependências antes de ligar os dois projetos.

## Próximos critérios para considerar a integração concluída

1. Compilar o motor de referência sem erros.
2. Empacotar o módulo `lib` como AAR ou integrá-lo como módulo Gradle, preservando bibliotecas nativas e manifesto.
3. Inicializar o motor no ciclo de vida da aplicação hospedeira.
4. Implementar seleção de APK, instalação no espaço virtual e abertura do aplicativo clonado.
5. Gerar o APK combinado e testar instalação, abertura, retorno e estabilidade em Android 14 no Xiaomi 12C.

## Limitações conhecidas

O VirtualApp_16 declara-se instável e não recomendado para produção. A compatibilidade anunciada com Android 14 não garante compatibilidade com todos os aparelhos ou aplicativos. Este workflow gera um APK de referência independente; ele não deve ser confundido com o APK final integrado do Android Multi IP BR.

## Licença e atribuição

O repositório de origem publica uma cópia da Apache License 2.0. Antes de distribuir uma versão derivada, manter a licença, avisos de copyright e atribuições exigidos, e conferir também as licenças de dependências e componentes nativos incluídos.

## Integração no app principal (branch `claude/espacos-virtuais`)

- O workflow principal compila o módulo `lib` do motor como AAR e o liga ao app.
- `MultiIpApp` inicializa o motor; `SpacesActivity` clona, instala, abre e remove apps nos espaços ANDROID 01 e 02.
- `targetSdk` reduzido para 33.
- No Android 13+, a tela dos espaços pede permissão de notificações e mídia.
- Apps só 32 bits são recusados em aparelhos 64 bits, com aviso (o motor não tem auxiliar 32 bits).
- Falta testar no Xiaomi 12C / Android 14.
- A VPN continua sendo uma só para o aparelho: os dois espaços usam o mesmo IP ao mesmo tempo.
