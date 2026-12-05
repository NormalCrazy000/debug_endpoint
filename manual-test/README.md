# Test manuale end-to-end

Questa guida ti fa verificare a mano, sul tuo PC, che l'Endpoint Debugger funzioni dall'inizio alla fine. Un publisher ZeroMQ manda messaggi SBE e Protobuf; l'app li riceve, li decodifica e tu confronti i valori con quelli attesi.

Per questo test servono **solo i file di questa cartella**. Il `demo-publisher` e la cartella `samples/` del progetto sono strumenti di sviluppo: non usarli qui, e non mescolare i loro schemi o topic con quelli di questa guida.

## In breve

| Cosa | Valore |
|---|---|
| Publisher | `manual-test/`, si avvia con `./gradlew run` |
| Indirizzo | `127.0.0.1`, porta **`5557`** |
| Schema SBE | `manual-test/schemas/quote.xml` |
| Schema Protobuf | `manual-test/schemas/order.proto` |
| Riga 1 | topic `md.quote.`, formato `sbe`, schema `quote.xml`, tipo: nessuno (`(by templateId)`) |
| Riga 2 | topic `orders.`, formato `protobuf`, schema `order.proto`, tipo `manualtest.Order` |

## Passi

### 1. Avvia il publisher

In un terminale, dalla radice del progetto:

```
cd manual-test
./gradlew run
```

La prima volta scarica le dipendenze e genera le classi dagli schemi: ci vuole un po'. Poi devi vedere:

```
publishing on tcp://*:5557 at 10 msg/s (format both: md.quote.<SYMBOL> = SBE Quote, orders.<SYMBOL> = Protobuf manualtest.Order). Ctrl-C to stop
sent 10 | last quote: quoteId=8 GBPUSD bid=1.085 ask=1.0852 side=BUY | last order: orderId=9 GBPUSD side=BUY qty=500000
```

Una riga `sent …` al secondo. Lascialo acceso per tutto il test.

Opzioni, da passare con `--args="…"`:

| Opzione | Default | Cosa fa |
|---|---|---|
| `--port <n>` | `5557` | porta su cui pubblica |
| `--rate <n>` | `10` | messaggi al secondo, distribuiti in modo regolare |
| `--format sbe\|protobuf\|both` | `both` | `sbe`: solo Quote SBE; `protobuf`: solo Order Protobuf; `both`: alterna i due tipi |

Per esempio `./gradlew run --args="--format sbe --rate 5"`. Questa guida usa il default `both`; `sbe` e `protobuf` servono per il [test con topic vuoto](#test-con-topic-vuoto), che simula un canale su cui passa un solo formato.

### 2. Avvia l'app

In un **altro** terminale, dalla radice del progetto:

```
./gradlew :app:run
```

### 3. Registra i due schemi

Gli schemi si registrano una volta sola, nella colonna di sinistra. Il pulsante `+ Add` è **in fondo alla colonna di sinistra**, sotto la lista `Schemas`:

```
┌─────────────────────┬──────────────────────────────
│ Connections         │ [+ New connection]
│ ┌─────────────────┐ │
│ │                 │ │
│ └─────────────────┘ │
│ Schemas             │
│ ┌─────────────────┐ │
│ │ quote.xml  (sbe)│ │
│ │ order.proto  (protobuf)
│ └─────────────────┘ │
│ [+ Add]   ◀── qui   │
└─────────────────────┴──────────────────────────────
```

1. Premi `+ Add` e scegli `manual-test/schemas/quote.xml`.
2. Premi di nuovo `+ Add` e scegli `manual-test/schemas/order.proto`.

Nella lista `Schemas` devi vedere `quote.xml  (sbe)` e `order.proto  (protobuf)`. L'app ricorda la libreria anche dopo la chiusura, quindi questo passo non va ripetuto.

> **Se nella lista ci sono altri schemi**, per esempio `market-data.xml` o `trade.proto` del demo di sviluppo, nei menu delle righe compariranno anche loro. Per questo test scegli sempre e solo `quote.xml` e `order.proto`. Se vuoi toglierli: tasto destro sullo schema nella lista `Schemas` → `Remove`.
>
> Lo stesso vale per la lista `Connections`: se c'è una connessione salvata da un tentativo precedente (per esempio sulla porta 5556 o con il topic `prices.`), non riaprirla per questo test. Crea quella nuova del passo 4, oppure cancellala con tasto destro → `Delete`.

### 4. Crea la connessione

Premi `+ New connection` in alto. Si apre una scheda con:

```
[ZeroMQ SUB ▾] tcp:// [127.0.0.1] : [5556] [Connect] [Save]
Topic [            ] [sbe ▾] [schema ▾] [(by templateId)] [x]
[+ topic]
```

1. **Cambia la porta da `5556` a `5557`.** La porta proposta è quella del demo di sviluppo, non del publisher di questa guida.
2. Riga 1, già presente: scrivi `md.quote.` nel campo Topic. Lascia il formato `sbe` e scegli `quote.xml` nel menu schema. Il tipo resta `(by templateId)`, perché per SBE il tipo si ricava dal messaggio.
3. Premi `+ topic` per aggiungere la riga 2: scrivi `orders.`, scegli il formato `protobuf`, lo schema `order.proto` e il tipo `manualtest.Order`. Il menu dei tipi può mostrare `loading...` per un attimo mentre legge il `.proto`.

Risultato atteso:

```
[ZeroMQ SUB ▾] tcp:// [127.0.0.1] : [5557] [Connect] [Save]
Topic [md.quote.] [sbe ▾]      [quote.xml ▾]   [(by templateId)]   [x]
Topic [orders.  ] [protobuf ▾] [order.proto ▾] [manualtest.Order ▾] [x]
```

### 5. Connetti

Premi `Connect`; il pulsante diventa `Disconnect`. Nella barra sotto le righe lo stato passa da `waiting for messages` a `receiving`, e `msg/s` vale circa 10. In tabella arrivano righe con colonne `Time`, `Topic`, `Type`, `Size`:

```
10:41:02.120  md.quote.EURUSD  Quote             83 B
10:41:02.221  orders.EURUSD    manualtest.Order  72 B
```

Selezionando una riga, in basso vedi a sinistra l'albero dei campi decodificati e a destra l'esadecimale dei due frame.

### 6. (Opzionale) Salva la connessione

Premi `Save` e dai un nome, per esempio `manual-test`. La connessione compare nella lista `Connections`; con un doppio clic la riapri già configurata.

## Valori attesi

Il publisher numera i messaggi con `i` = 0, 1, 2, …. Con il default `--format both` alterna i due tipi:
- `i` **pari**: un `Quote` SBE sul topic `md.quote.<SYMBOL>`;
- `i` **dispari**: un `Order` Protobuf sul topic `orders.<SYMBOL>`.

Ogni coppia Quote/Order usa lo stesso simbolo, a rotazione `EURUSD` → `GBPUSD` → `USDJPY` (il simbolo è `SYMBOLS[(i / 2) % 3]`).

Con `--format sbe` o `--format protobuf` invece tutti i messaggi sono di quel tipo: `i` conta solo quelli, e il simbolo cambia a ogni messaggio (`SYMBOLS[i % 3]`). Le formule dei valori qui sotto non cambiano.

La numerazione riparte da 0 a ogni avvio del publisher, e l'app di solito si collega dopo: la prima riga che vedi non è `i = 0`. Usa le formule.

**Quote** (`md.quote.<SYMBOL>`, SBE, 83 B)

| Campo | Valore |
|---|---|
| `quoteId` | `i` |
| `symbol` | come sopra |
| `bid` | `1.0842 + (i % 100) × 0.0001`, arrotondato a 5 decimali |
| `ask` | `bid + 0.0002` |
| `bidSize` / `askSize` | `1000000` / `2000000` |
| `side` | `BUY` se `i % 4 == 0`, altrimenti `SELL` |
| `levels` | 2 voci: `[0]` price = bid, size `500000`; `[1]` price = bid − 0.0001, size `750000` |
| `venue` | `LMAX` (campo a lunghezza variabile) |

**Order** (`orders.<SYMBOL>`, Protobuf `manualtest.Order`, circa 72 B)

| Campo | Valore |
|---|---|
| `order_id` | `i` |
| `symbol` | come sopra |
| `side` | `BUY` se `i % 4 == 1`, altrimenti `SELL` |
| `price` | `1.085` |
| `quantity` | `100000 × (i % 5 + 1)`, cioè un valore tra 100000 e 500000 |
| `trader` | `id = T42`, `name = Mario Rossi` (messaggio annidato) |
| `tags` | `[0] = manual`, `[1] = e2e` (campo ripetuto) |
| `created_at` | `seconds` / `nanos` dell'istante di invio (`google.protobuf.Timestamp`) |

Esempio, verificato con i decoder dell'app:
- `i = 53`: `orders.USDJPY`, `order_id = 53`, `side = BUY`, `quantity = 400000`;
- `i = 54`: `md.quote.EURUSD`, `quoteId = 54`, `bid = 1.0896`, `ask = 1.0898`, `side = SELL`, levels `1.0896/500000` e `1.0895/750000`.

## Checklist

- [ ] Arrivano righe di entrambi i tipi: `Quote` su `md.quote.*` e `manualtest.Order` su `orders.*`. Nessuna riga ha il simbolo ⚠.
- [ ] I campi di un Quote corrispondono alla tabella per il suo `quoteId`, comprese le due voci di `levels` e `venue = LMAX`.
- [ ] I campi di un Order corrispondono alla tabella per il suo `order_id`, compresi `trader`, i due `tags` e `created_at`.
- [ ] Premi `Pause`, prendi una riga `sent …` del publisher e trova in tabella le righe con quel `quoteId` e `order_id`: simbolo, bid, ask, side e quantity coincidono. A 10 msg/s le righe più recenti sono di solito qualche messaggio più avanti dell'ultima riga stampata.
- [ ] Il pannello esadecimale mostra due frame: il testo del topic, poi il payload.
- [ ] Filtri, da scrivere nel campo `Filter:`:
  - `symbol = GBPUSD`: solo righe GBPUSD, di entrambi i tipi;
  - `quantity > 300000`: solo Order con 400000 o 500000;
  - `side = BUY AND symbol = EURUSD`;
  - `trader.name = "Mario Rossi"`: solo Order;
  - `levels.size > 600000`: solo Quote;
  - `venue contains LMA`;
  - `symbol =` (incompleto): il campo diventa rosso e le righe non cambiano.
- [ ] `Pause` congela le righe mentre `msg/s` continua ad aggiornarsi e lo stato è `paused`; ripremendolo si riparte.
- [ ] `Clear` svuota la lista, e le nuove righe continuano ad arrivare.
- [ ] Salva la connessione, chiudi e riapri l'app, fai doppio clic sulla connessione: tornano le stesse due righe, compreso il tipo `manualtest.Order`.
- [ ] Ferma il publisher (Ctrl-C): l'app resta aperta e `msg/s` scende a 0. Riavvialo: le righe riprendono da sole, senza riconnettere.
- [ ] Opzionale, test di carico: riavvia il publisher con `./gradlew run --args="--rate 20000"`. L'interfaccia resta reattiva e `dropped:` resta a 0 o quasi.

## Test con topic vuoto

Un topic vuoto sottoscrive **tutti** i topic del canale e li decodifica tutti con lo stesso schema. Ha senso quando su un canale passa un solo formato, o SBE o Protobuf. Per simularlo, il publisher si avvia con `--format sbe` o `--format protobuf`.

Le righe dei topic si modificano solo da disconnessi: se sei connesso, premi prima `Disconnect`.

**Canale SBE**

1. Ferma il publisher (Ctrl-C) e riavvialo con:
   ```
   ./gradlew run --args="--format sbe"
   ```
   La prima riga ora dice `format sbe: only md.quote.<SYMBOL> = SBE Quote`.
2. Nell'app, sulla porta `5557`, lascia **una sola riga**: Topic **vuoto**, formato `sbe`, schema `quote.xml`. Togli le altre righe con `x`.
3. Premi `Connect`.

Devi vedere solo righe `Quote`, con topic `md.quote.EURUSD`, `md.quote.GBPUSD`, `md.quote.USDJPY` a rotazione (un simbolo diverso a ogni messaggio), e nessuna ⚠. Esempio: `quoteId = 28` → `GBPUSD`, `side = BUY`, `bid = 1.087`.

**Canale Protobuf**

1. Premi `Disconnect`. Ferma il publisher e riavvialo con:
   ```
   ./gradlew run --args="--format protobuf"
   ```
2. Cambia la riga: Topic sempre **vuoto**, formato `protobuf`, schema `order.proto`, tipo `manualtest.Order`.
3. Premi `Connect`.

Devi vedere solo righe `manualtest.Order` su `orders.EURUSD`, `orders.GBPUSD`, `orders.USDJPY` a rotazione, e nessuna ⚠. Esempio: `order_id = 29` → `USDJPY`, `side = BUY`, `quantity = 500000`.

**Controprova (facoltativa)**

Con la stessa riga a topic vuoto riavvia il publisher **senza** `--format` (cioè `both`). Metà delle righe avrà ⚠: un canale con due formati non si può leggere con un solo schema. Vedi la voce corrispondente in [Problemi comuni](#problemi-comuni).

**Tornare al test principale**

Riavvia il publisher **senza** `--format` e rimetti le due righe del passo 4 (`md.quote.` e `orders.`). Se avevi salvato la connessione `manual-test`, non premere `Save` mentre hai la riga a topic vuoto, altrimenti la sovrascrivi: per il test con topic vuoto, se vuoi salvarlo, usa un nome diverso, per esempio `manual-test-vuoto`.

## Problemi comuni

**Il menu schema della riga è vuoto.**
Causa: nessuno schema di quel formato è registrato nella libreria. Il menu mostra solo gli schemi registrati con `+ Add`, filtrati per formato (`sbe` → `.xml`, `protobuf` → `.proto`).
Cosa fare: passo 3, `+ Add` in fondo alla colonna di sinistra. Controlla anche il formato della riga: con `sbe` il menu mostra gli schemi `.xml` registrati (deve esserci `quote.xml`), con `protobuf` quelli `.proto` (deve esserci `order.proto`). Se compaiono anche altri schemi, come `market-data.xml` o `trade.proto` del demo, ignorali.

**Tutte le righe hanno ⚠ e l'errore dice `IndexOutOfBoundsException: Range [...] out of bounds`, oppure `unknown templateId`.**
Causa: lo schema associato al topic non è quello con cui il publisher codifica i messaggi. Esempio tipico: il topic `prices.EUR` del `demo-publisher` (porta 5556) associato a `quote.xml` di questa guida. I due schemi hanno entrambi un messaggio con templateId 1, quindi il decoder legge un `MarketData` come se fosse un `Quote` e va oltre la fine del messaggio.
Cosa fare: usa solo la configurazione della tabella "In breve": porta `5557`, `md.quote.` → `quote.xml`, `orders.` → `order.proto`.
Nel [test con topic vuoto](#test-con-topic-vuoto) la causa tipica è un'altra: il formato della riga non è quello del publisher (per esempio riga `sbe` con publisher avviato con `--format protobuf`; in quel caso l'errore può anche essere `invalid protobuf for manualtest.Order: …`). Lì il formato della riga deve essere lo stesso del `--format` del publisher.

**Con il topic vuoto, metà delle righe ha ⚠: `unknown templateId <numero>` (riga `sbe`) oppure `invalid protobuf for manualtest.Order: Protocol message tag had invalid wire type.` (riga `protobuf`).**
Causa: il publisher manda entrambi i formati (`--format both`, il default), ma una riga a topic vuoto decodifica tutto con un solo schema: i messaggi dell'altro formato non si possono leggere.
Cosa fare: riavvia il publisher con `--format sbe` o `--format protobuf`, uguale al formato della riga. Oppure, se il canale ha davvero due formati, usa due righe con topic `md.quote.` e `orders.` come nel passo 4.

**Lo stato resta `waiting for messages` e non arriva niente.**
Causa: il publisher non è acceso, la porta è sbagliata (la connessione nuova propone `5556`, qui serve `5557`), oppure i topic non corrispondono. ZeroMQ non dà errore se dall'altra parte non c'è nessuno: continua ad aspettare.
Cosa fare: controlla che il terminale del publisher stampi `sent …`, che la porta sia `5557` e che i topic siano esattamente `md.quote.` e `orders.`, con il punto finale.

**Arrivano solo i Quote, oppure solo gli Order.**
Causa: il publisher è stato avviato con `--format sbe` o `--format protobuf`, quindi manda un solo tipo; oppure nell'app manca una delle due righe, o il suo topic è scritto male.
Cosa fare: per il test principale avvia il publisher senza `--format` (la prima riga deve dire `format both`) e controlla che ci siano entrambe le righe del passo 4.

**Premendo `Connect` compare "Cannot connect" con `topic '…': choose a schema` o `choose a message type`.**
Causa: in quella riga manca lo schema, oppure (riga `protobuf`) il tipo del messaggio.
Cosa fare: completa la riga come nel passo 4. Per `orders.` il tipo è `manualtest.Order`.

**Il menu tipo della riga `protobuf` mostra `(schema error)`.**
Causa: l'app non riesce a leggere il `.proto` scelto. Passando il mouse su `(schema error)` vedi il motivo.
Cosa fare: controlla di aver registrato `manual-test/schemas/order.proto` e che il file esista ancora in quel percorso: la libreria ricorda il percorso, non una copia del file.

**Il publisher dice `error: port 5557 already in use`.**
Causa: un altro publisher, o un altro programma, usa già quella porta. Spesso è un publisher lasciato acceso in un altro terminale.
Cosa fare: chiudilo, oppure avvia questo su un'altra porta, per esempio `./gradlew run --args="--port 5558"`, e usa la stessa porta nell'app.

## Avvio senza Gradle

`./gradlew installDist` crea `build/install/manual-test/bin/manual-test`. Lo script passa già `--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED`, che serve su Java 17 alle classi SBE generate. Se avvii `ManualPublisher` da un IDE, aggiungi tu la stessa opzione alla JVM.

## Com'è fatto il kit

Questa cartella ha una build Gradle propria, separata da quella dell'app e senza codice in comune. Il publisher codifica i messaggi con classi **generate in fase di build** dagli schemi in `schemas/`: sbe-tool per SBE, protoc per Protobuf (scaricato come dipendenza Maven, non serve installarlo). È lo stesso modo in cui lavora un produttore reale, così un errore nei decoder dell'app non può essere nascosto dallo stesso errore nel publisher.

| File | Cos'è |
|---|---|
| `schemas/quote.xml` | Schema SBE: id 7, versione 1, little-endian. Un messaggio, `Quote` (templateId 1). |
| `schemas/order.proto` | proto3, package `manualtest`, messaggio `Order`. Importa `google/protobuf/timestamp.proto`, che l'app risolve da sola. |
| `src/main/java/manualtest/ManualPublisher.java` | Il publisher. Opzioni `--port` (default 5557), `--rate` (messaggi al secondo, default 10) e `--format sbe\|protobuf\|both` (default `both`). |
