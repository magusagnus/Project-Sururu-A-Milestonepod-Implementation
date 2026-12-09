# Projeto Sururu

**Aplicativo para download de dados do Milestone Pod Offline.**

O Sururu baixa, por Bluetooth, os dados que o sensor de corrida **Milestone Pod** guarda na própria memória, analisa tudo no seu
computador e deixa você ver, comparar e exportar suas corridas **sem conta, sem internet e sem servidor**.

> ## Aviso importante
>
> **Este é um projeto independente e não oficial. Ele não tem nenhuma relação com a Milestone Sports, com a Zwift ou com
> qualquer empresa ligada ao Milestone Pod.**
>
> * **Não contém código da empresa.** O programa foi escrito do zero. Não há aqui código, arquivos, imagens, textos ou
>   qualquer outro recurso retirado do aplicativo original ou dos servidores dela.
> * "Milestone", "MilestonePod" e "Zwift" são marcas de seus respectivos donos e aparecem aqui só para identificar o
>   aparelho compatível.
> * Sem garantias. Use por sua conta e risco. Os dados originais ficam sempre no pod (o Sururu nunca apaga nada dele).

## A história

A **Milestone Sports** (fundada em 2013) criou o **MilestonePod**, um sensor pequeno e barato, feito para ficar no tênis, que
guarda na memória o que acontece em cada passo: cadência, tamanho da passada, tempo de contato com o chão, balanço da perna,
tipo de pisada, distância e ritmo. Depois de correr, você sincronizava o pod com o aplicativo no celular e via a análise. Em
2018, a **Zwift** comprou a Milestone e o aparelho passou a ser vendido também como **Zwift RunPod**.

Depois disso, o suporte ao aplicativo do Milestone foi encerrado. O produto foi descontinuado, e os **servidores que o
aplicativo usava saíram do ar**. Nos fóruns públicos da Zwift, vários clientes contaram que o aplicativo passou a mostrar
"Server communication error" de uma hora para outra, que as métricas detalhadas do app do Milestone (que, segundo eles, nem o
app da Zwift mostra) deixaram de estar disponíveis e que não ficou claro como continuar acessando os dados do aparelho. Alguns
pediram o mínimo: religar o servidor, tirar a exigência de login ou liberar o código do aplicativo. Até onde se sabe, esses
pedidos não resultaram em uma versão offline.

O resultado: muitas pessoas ficaram com um sensor que **continua ligando, continua medindo e continua guardando os
dados**, mas sem nenhum programa capaz de lê-los. Os dados estão lá; só falta quem os leia. O Sururu existe para isso.

## O que o Sururu faz

**Conversa com o pod (Bluetooth)**

* Baixa os exercícios gravados na memória do pod. Tolera a perda de pacotes (comum no Bluetooth do PC), retoma de onde parou
  e confere os dados por "votação" entre várias leituras.
* Junta o que baixou com os arquivos que você já tinha, sem perder nada.
* Lê versão, bateria e relógio do pod, e **acerta o relógio** com o do computador (só depois de garantir que o download
  está completo).
* Mostra o estado do pod nos LEDs (verde = tudo certo; vermelho = bateria baixa ou exercício novo para baixar).
* Monitor **ao vivo**: cadência, ritmo, tempo de contato, pisada, impacto e balanço da perna em tempo real.

**Análise (funciona também sem Bluetooth, com dados já baixados)**

* Junta os registros de cada minuto em atividades e separa **corrida** de **caminhada**.
* Marca registros danificados ou suspeitos, em vez de escondê-los.
* Calcula distância, ritmo, cadência, contato com o chão, tempo de voo, tamanho do passo, pisada, impacto, parciais por
  quilômetro e outros números.
* Estima valores derivados (rigidez vertical e da perna, oscilação vertical, força de pico, calorias). Esses valores são
  **estimativas** por um modelo físico simples e aparecem sempre marcados como "est.".
* Ajuste de início e fim de uma atividade (por exemplo, quando o pod ficou ligado no bolso).

**Gráficos e exportação**

* Compara várias medidas da mesma atividade (curvas sobrepostas ou dispersão), histórico entre atividades e quilômetros por mês.
* Exporta **CSV** (resumo e por minuto), **TCX**, **FIT** e uma **imagem PNG** de cada atividade, para você guardar ou enviar
  manualmente a serviços que aceitem esses formatos.

## O que o Sururu NÃO faz

Boa parte do aplicativo original dependia de contas e de um servidor da empresa. Com o servidor desligado, isto **não é
possível** e o Sururu não tenta imitar:

* **Não existe conta nem login.** Também não há nuvem: nada é enviado para lugar nenhum e nada fica guardado fora do seu aparelho.
* **Não recupera o que ficou só no servidor.** Se uma corrida antiga existia apenas na conta do aplicativo original, ela se
  perdeu com o servidor. O Sururu só lê o que **ainda estiver na memória do pod**, e essa memória é **circular**: com o tempo,
  o próprio pod sobrescreve os registros mais antigos. Por isso, **sincronize com frequência**.
* **Não atualiza o firmware do pod nem o calibra.** Essas funções eram feitas pelo aplicativo original e passavam pelo servidor.
  O Sururu só lê a versão do firmware. (Ele também nunca usa o comando de apagar a memória do pod.)
* **Não tem planos de treino, desafios, ranking, amigos nem qualquer recurso social.** Eram serviços do servidor.
* **Não sincroniza sozinho com Strava, Garmin Connect, Zwift e semelhantes.** O caminho é exportar o TCX ou o FIT e enviar à mão.
* **Os números podem diferir um pouco dos do app original.** Parte do cálculo era feita no servidor. O Sururu refaz as contas
  localmente, usando as mesmas regras que conseguimos conferir (por exemplo, só passos com cadência acima de 140 contam como
  corrida) e validando com dados reais, mas não há como comparar contra o servidor que não existe mais. As estimativas
  derivadas são do próprio Sururu, não do original.
* **Não substitui um relógio com GPS.** A distância vem do pod, que mede por passos, e pode errar conforme o seu passo.

O pod só anuncia por Bluetooth por pouco tempo depois de se mexer. Acorde-o com um toque ou movimento curto e deixe-o parado.

## Licença

MIT.
