# Earlier performance measurements

These results describe previous builds and different test configurations. For the current installation and controls see [0.7.0 measurements](RELEASE7.md).

## Results from 0.6.0

Parallel Sector is a standalone Java 28 performance agent for **Starsector 0.98.5a-RC10**. On this Windows machine, the full **balanced.properties** profile improved normal-speed campaign FPS with the measured 330-mod pack. For the limiter alone use **timer.properties**. The unconfigured agent retains the conservative campaign default. No installer, game JAR edit or saved-game field is required.

| Workload | Without Parallel Sector | 0.6.0 | 1% low change |
| --- | ---: | ---: | ---: |
| Normal-speed campaign, balanced | 157.5 FPS | **177.4 FPS** | 34.9 → 33.2 FPS |
| Automated battle without gameplay mods, combat | 150.4 FPS | **236.0 FPS** | 49.5 → 129.0 FPS |

The balanced profile also improved on 0.5.0 paced by 7.1% in the two matched pairs. The campaign still has long stalls. Including five additional seconds changed the direction of the low. The combat gain comes largely from the Windows limiter fix. Off-thread math alone has a smaller opportunity to help.

[Campaign report](results/BalancedFPS.html) · [Combat report](results/CombatFPS.html) · [Worker results and limitations](BATCHES.md)

## 0.5.0 and 0.4.0

**The 0.5.0 fleet worker was experimental.** In two normal-speed pairs 0.4.0 paced averaged 184.9 FPS and the 0.5.0 fleet profile averaged 183.0 FPS. In a separate validation run all 28,403 available distances matched. The worker usually finished after the game needed the result. Across the seven-run series the full 0.5.0 fleet profile averaged 181.9 FPS and a 32.9 FPS 1% low. The two runs without Parallel Sector averaged 163.6 FPS and a 36.9 FPS 1% low.

[0.5.0 campaign comparison](results/FleetFPS.html) · [CPU and worker results](FLEET.md)

**In 0.4.0, normal-speed campaign FPS rose from 171.99 to 184.09 (+7.04%) with paced.properties** in two matched pairs on a copied 330-mod Nexerelin save. The final-minute gain was 6.19%. The primary 1% low fell from 37.24 to 35.98 FPS. Long stalls remain, and extending the timing window by five seconds changes the direction of the low. The experimental 60 ms budget was inconsistent.

[Earlier 0.4.0 FPS comparison](results/FinalFPS.html) · [All trials and limitations](BENCHMARKS.md) · [Configuration and compatibility](COMPATIBILITY.md)

The test measured game-loop intervals at 1280×800 with VSync off and a 240 FPS limit. The test cannot predict an individual FPS increase in a different scene. The default and campaign profiles use the same two optimizations. The 2× mod experiment remains unproven and its earlier build lost FPS.
