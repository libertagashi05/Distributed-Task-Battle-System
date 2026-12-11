# Distributed Task Battle System

Projekt për lëndën **Programimi i Distribuar**: aplikacion Java i shpërndarë me Socket/ServerSocket, multithreading, mikroshërbime dhe Java RMI.

Raporti i plotë: [docs/RAPORTI.md](docs/RAPORTI.md), diagrami: [docs/arkitektura.svg](docs/arkitektura.svg)

## Kompilimi

Duhet JDK 17+ (`java -version`). Nuk ka librari të jashtme.

```
build.bat          (Windows)
./build.sh         (macOS / Linux)
```

Krijohet `taskbattle.jar`. Në laptopët e tjerë mjafton të kopjohet `taskbattle.jar` dhe skriptet `run-*.bat`.

## Ekzekutimi në 3 laptopë (në të njëjtin Wi-Fi)

| Laptop | Komanda |
|---|---|
| A | `open-firewall.bat` (një herë, si Administrator) |
| A | `run-gateway.bat` → shënoni IP-në që shfaqet, p.sh. `192.168.1.10` |
| A | `run-score.bat --host localhost` |
| C | `run-solver.bat --host 192.168.1.10 --name Alice` |
| C | `run-solver.bat --host 192.168.1.10 --name Bot --auto` (opsionale, zgjidh vetë me thread pool) |
| B | `run-task.bat --host 192.168.1.10` |
| çdo laptop | `run-gui.bat --rmi-host 192.168.1.10` (scoreboard live me RMI) |

Me **2 laptopë**: Gateway + Score + Task në laptopin A, Solver(s) + GUI në laptopin B.

Test në një laptop: `start-all-local.bat`.

## Komandat

**Task Service:** `new`, `new PRIME`, `custom SORT 9,4,7,1`, `burst 5`, `auto 8`, `stop`, `target ALL|ANY|<emër>`, `services`, `score`, `help`, `quit`

**Solver:** `list`, `T001 olleh` (ose `solve T001 olleh`), `auto on|off`, `score`, `help`, `quit`

**Score Service:** `board`, `tasks`, `reset`, `quit`  **Gateway:** `list`, `stats`, `quit`

## Parametrat

| Parametri | Parazgjedhja | Përshkrimi |
|---|---|---|
| `--host` | `localhost` | IP e Gateway-t |
| `--port` | `5000` | porta e Gateway-t |
| `--name` | – | emri unik i shërbimit |
| `--rmi-host` | = `--host` | IP e Score Service (RMI) |
| `--rmi-port` | `1099` | porta e RMI registry |
| `--advertise-ip` | zbulohet vetë | (Score) IP që u jepet klientëve RMI |
| `--auto [s]` | – | (Task) dërgo detyrë çdo s sekonda; (Solver) zgjidh automatikisht |
| `--threads` | `4` | (Solver) madhësia e thread pool |
| `--error-rate` | `15` | (Solver AUTO) % e përgjigjeve qëllimisht të gabuara |
| `--timeout` | `15` | (Gateway) sekonda pa heartbeat para shkëputjes |

## Probleme të shpeshta

- **"Cannot reach Gateway … timed out"** → firewall në laptopin A (`open-firewall.bat`), ose laptopët nuk janë në të njëjtin rrjet. Rrjetet e universitetit shpesh i bllokojnë lidhjet mes pajisjeve: përdorni hotspot nga telefoni.
- **`score` jep "RMI not reachable"** → nisni Score Service me `--advertise-ip <IP e Wi-Fi e laptopit A>` dhe hapni portat 1099 dhe 1100.
- **NAME_TAKEN** → dy shërbime me të njëjtin `--name`; ose prisni 15 s pas një shkëputjeje që Gateway ta heqë lidhjen e vjetër.
