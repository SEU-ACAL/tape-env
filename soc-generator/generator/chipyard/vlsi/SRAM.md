# SRAM 集成

## TSMC28

调用 `soc-generator` 目标时设置 `USE_TSMC28_SRAM=1`，可将顶层时序存储器替换为
`tsmc28_sram_library.mdf.json` 中的离散宏：

```sh
make -C soc-generator SIM=vcs USE_TSMC28_SRAM=1 verilog
```

该 Makefile 片段使用 `--mode strict`，若任一顶层时序存储器无法映射至列出的单端口宏，
生成会失败。宏库采用 TSMC 的 `CLK/CEB/WEB/A/D/Q` 接口，其中 `CEB` 与 `WEB` 为低有效；
所需的 `RTSEL` 和 `WTSEL` 引脚被固定为每个宏的特征化默认值。

`tsmc28_sram_sim.sources` 会展开为构建目录中的文件列表，包含用于 VCS 或 Verilator 的
`ssg0p81v125c` TSMC 时序模型。可通过 `TSMC28_SRAM_ROOT`、`TSMC28_SRAM_MDF` 与
`TSMC28_SRAM_SIM_SOURCES` 适配其他安装位置或生成的宏集合。

综合时，应为生成的 `*.top.mems.v` 报告的每个宏添加 `NLDM/*_ssg0p81v125c.lib`。布局布线时，
添加匹配的 `LEF/*.lef` 和 `GDSII/*.gds`，并保持相同的宏模块名。不得将仿真 Verilog 模型用作
综合源。

## SMIC180

`TapeoutConfig` 和 `TapeoutRocketConfig` 默认强制设置 `USE_SMIC180_SRAM=1`，将顶层时序存储器替换为 SMIC S018SP 宏：

```sh
make -C soc-generator SIM=vcs CONFIG=TapeoutConfig verilog
```

位于 `chipyard.mk` 默认路径的 SMIC 库提供 Tapeout 配置和 Pebble Buckyball 所需的宏。宏采用
`CLK/CEN/WEN/A/D/Q` 接口，其中 `CEN` 和 `WEN` 为低有效。`chipyard_sram_64x128`、`chipyard_sram_256x64`、
`chipyard_sram_512x64_bw_mux4` 和 `chipyard_sram_32x84_bw_mux4` 另有低有效 `BWEN` 位写使能。
`smic180_sram_sim.sources` 会展开为对应 Verilog 模型。默认 `SMIC180_SRAM_SIM_FLAGS=+notimingcheck` 保留功能仿真并关闭库的时序
检查；时序签核应使用 SDF 或 STA。可通过 `SMIC180_SRAM_ROOT`、`SMIC180_SRAM_MDF`、
`SMIC180_SRAM_SIM_SOURCES` 与 `SMIC180_SRAM_SIM_FLAGS` 适配其他库交付版本。

一次构建只能选择一种硬 SRAM 工艺；TSMC28 流程仍可通过 `USE_TSMC28_SRAM=1` 使用。

## SMIC180 BootROM

`TapeoutConfig` 默认强制使用 S018VM 的固定 `1024x64` 宏
`S018VM_X64Y16D64_PM` 替换 BootROM，并以 `128x64`
宏 `S018VM_X8Y16D64_PM` 替换 JTAG Debug Module 的 Debug ROM。后者物理容量为
1 KiB，其中仅前 128B 是 Debug ROM 镜像，其余内容补零：

```sh
make -C soc-generator/sims/vcs CONFIG=TapeoutConfig verilog
```

ROM 宏必须预先放置在 `/data2/smic180/rom-ip/{bootrom,debugrom}`，构建只读取其中的
Verilog 模型和物理交付物，不生成或更新 ROM。可用 `SMIC180_ROM_CACHE_DIR=/path/to/rom-ip`
覆盖缓存根目录；若对应 Verilog 宏不存在，构建会直接报错。ROM 镜像、CDK、JDK 和
compiler 的变化都不会触发 ROM 生成。
Debug ROM 使用同步 64-bit 宏，并在请求后的下一个周期返回对应的 64-bit word。
非 Tapeout 配置仍可通过 `USE_SMIC180_ROM=0` 保留普通 ROM；P2E 配置会忽略该选项，始终保留普通 ROM。

## Tapeout 配置检查

选择工艺库前，先检查 `TapeoutConfig` 的实际 SRAM 规格。`mrw` 的 `mask_gran` 表示每个写掩码控制的数据位数：

```sh
sed -n '1,200p' \
  soc-generator/sims/vcs/generated-src/chipyard.harness.TestHarness.TapeoutConfig/\
chipyard.harness.TestHarness.TapeoutConfig.top.mems.conf
```

SMIC180 下，Rocket L1 DCache 的 `512x64` data array（`mrw`、`mask_gran=8`）映射为一颗
`chipyard_sram_512x64_bw_mux4`。MacroCompiler 把每个字节的掩码展开至对应的 8 根 `BWEN`，
并按端口极性取反。库中的普通 `512x64` 和 `512x8` 宏仍供其他存储器使用。
L2 directory 的 `32x168`（`mrw`、`mask_gran=21`）映射为两颗 `chipyard_sram_32x84_bw_mux4`。
两颗并行读取同一个 set，每颗存四个 way，单个 way 的写掩码控制对应的 21 根 `BWEN`。
Pebble scratchpad 有 8 个 `256x64` bank（共 16 KiB），每个 bank 映射为一颗带 `BWEN` 的
`chipyard_sram_256x64`（`mrw`、`mask_gran=8`）。SMatMul 的 `64x256` 累加器映射为两颗
`64x128` 宏。Im2col 的两个 `64x8` 行缓冲各映射为一颗 `64x21` 宏。
严格模式下，所选库的 MDF、仿真 Verilog filelist 和物理交付物必须覆盖实际使用的规格。

若使用独立的 TSMC28 宏库交付，在命令中同时覆盖三个变量：

```sh
make -C soc-generator/sims/vcs CONFIG=TapeoutConfig USE_TSMC28_SRAM=1 \
  TSMC28_SRAM_ROOT=/path/to/sram-library \
  TSMC28_SRAM_MDF=/path/to/sram-library.mdf.json \
  TSMC28_SRAM_SIM_SOURCES=/path/to/sram-sim.sources \
  verilog
```

使用 SMIC180 SRAM 替换后，对 `TapeoutConfig` 执行端到端 VCS JTAG 冒烟测试的步骤见
[VCS_JTAG_CN.md](VCS_JTAG_CN.md)。
