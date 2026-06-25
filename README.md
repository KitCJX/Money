# Money

Money is a Java Paper plugin for Minecraft/Paper `1.26.2`. It gives players a simple server balance, lets players transfer money to each other, and lets admins manage balances.

Money depends on `CJXCore` for shared text styling, `CjxEconomyService`, and Citizens for Banker NPCs. It soft-depends on `Reclaim` only for safe load ordering.

## Build

Requirements:

- Java 25+
- Gradle wrapper from this repository
- `CJXCore` checked out next to this repository
- Paper API dependency access from `https://repo.papermc.io/repository/maven-public/`
- Citizens installed on the server

Expected local checkout layout:

```text
MinecraftPlugins/
├── CJXCore/
└── Money/
```

Build Money from the `Money` repository root:

```bash
./gradlew clean build
```

The plugin jars will be created in:

```text
build/libs/Money-1.0.0.jar
```

Copy the Money jar and the CJXCore jar into your Paper server `plugins/` folder, and install Citizens. `CJXCore` and Citizens must be installed with Money.

## Commands

```text
/money
/money balance [player]
/money pay <player> <amount>
/pay <player> <amount>
/money history [player]
/money top [wallet|bank|total]
/money bank
/money bank deposit <amount|all>
/money bank withdraw <amount|all>
/money bank access
/money bank upgrade
/money banker spawn
/money banker remove
/money banker list
/money shop create <buy|sell> <price>
/money shop remove
/money shop info
/money shop list
/money admin set <player> <amount>
/money admin add <player> <amount>
/money admin remove <player> <amount>
/money admin reset <player>
/money admin bankset <player> <amount>
/money admin bankadd <player> <amount>
/money admin bankremove <player> <amount>
/money admin bankreset <player>
```

`/money` shows your own balance.

`/money balance [player]` shows your own balance or, with permission, another known player's balance.

`/money pay <player> <amount>` transfers wallet money to an online or known offline player. Large transfers require repeating the same command within the configured confirmation window.

`/money bank` opens the same bank menu used by Banker NPCs. Players can deposit wallet money into the bank, withdraw bank money to the wallet, or buy temporary direct bank spending.

`/money banker spawn` creates a persistent Citizens player NPC at your location. Players can right-click the Banker to open the bank GUI.

`/money shop create <buy|sell> <price>` creates a chest shop from the chest or barrel you are looking at and the item in your hand. `buy` means players buy that item from your container. `sell` means players sell that item to your container and you pay them.

Admin commands can manage online players and known accounts. A player becomes known after joining once. Admin commands accept optional reasons after the amount.

## Permissions

```text
money.balance
money.balance.others
money.pay
money.history.others
money.bank
money.shop
money.admin
```

## Config

```yaml
currency-symbol: "$"
currency-symbol-before: true
decimal-places: 2
initial-balance: 0.00
max-balance: 999999999.99
max-transfer: 1000000.00
large-transfer-confirm-threshold: 10000.00
large-transfer-confirm-seconds: 15
top-limit: 10
history-limit: 8
max-history-entries: 1000
save-after-command: true
death-wallet-loss-percent: 0.10
death-wallet-loss-max: 1000.00
bank-interest-rate: 0.01
bank-interest-max: 5000.00
bank-interest-interval-minutes: 60
bank-access-cost: 100.00
bank-access-duration-minutes: 30
bank-tiers:
  starter:
    name: "Starter"
    upgrade-cost: 0.00
    bank-limit: 50000.00
    interest-cap: 500.00
  gold:
    name: "Gold"
    upgrade-cost: 10000.00
    bank-limit: 250000.00
    interest-cap: 2500.00
  diamond:
    name: "Diamond"
    upgrade-cost: 75000.00
    bank-limit: 1000000.00
    interest-cap: 5000.00
banker:
  name: "Banker"
  citizens-skin: ""
```

Balances are stored in:

```text
plugins/Money/balances.yml
plugins/Money/transactions.yml
plugins/Money/bankers.yml
plugins/Money/shops.yml
```

## Plugin Service

Money registers `me.cjx.core.economy.CjxEconomyService` through Bukkit's `ServicesManager`. Future CJX plugins can depend on `CJXCore`, look up that service, and read or update balances without depending on Money internals.
