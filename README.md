# DDR hardware project

A DDR4 performance testing project on the Xilinx Alveo U200 (`xcu200`). The hardware is written in Chisel and generates `DDRU200Top.sv`. A SystemVerilog wrapper, `U200BoardTop.sv`, connects the generated design to the board-level DDR4 interface.

The development environment uses Vivado **2025.1**, Mill **0.9.12**, Java **11**, and Python **3.10.12**. The Mill build specifies Scala **2.12.13** and Chisel **3.4.4**.

The corresponding data processing scripts, experiment results, and plotting instructions are available in [ddr-software](https://github.com/wangzifan569/ddr-software).

## Repository structure

- [build.sc](build.sc): Mill build definition. It declares the `common`, `ddr`, and `project_foo` modules. The DDR RTL generation flow uses the `ddr` module.
- [postElaborating.py](postElaborating.py): Invokes Chisel elaboration, post-processes the generated SystemVerilog, and prints Tcl commands for debug IP creation when requested.
- [config.json](config.json): Output paths and debug configuration used by the generation script.
- [ddr/](ddr/): DDR hardware source code.
  - [src/Elaborate.scala](ddr/src/Elaborate.scala): RTL generation entry point, including the `DDRU200Top` and `DDRTOP` targets.
  - [src/DDRU200Top.scala](ddr/src/DDRU200Top.scala): U200 DDR design top module.
  - [src/DDRU200Driver.scala](ddr/src/DDRU200Driver.scala): U200 DDR test driver implementation.
  - [src/DDRU200Perf.scala](ddr/src/DDRU200Perf.scala): U200 DDR performance test implementation.
  - [src/DDR4_mig_blackbox.scala](ddr/src/DDR4_mig_blackbox.scala): Chisel black-box interface for the DDR4 MIG IP.
  - [src/Interface.scala](ddr/src/Interface.scala): Interface definitions used by the DDR design.
  - [src/DDRTOP.scala](ddr/src/DDRTOP.scala), [src/DDR_driver.scala](ddr/src/DDR_driver.scala), and [src/DDRSeqPerf.scala](ddr/src/DDRSeqPerf.scala): Additional DDR top-level, driver, and performance test sources.
  - [U200BoardTop.sv](ddr/U200BoardTop.sv): Board-level wrapper that instantiates `DDRU200Top`.
- [common/](common/): Shared Chisel hardware library.
  - [src/axi/](common/src/axi/): AXI-related components.
  - [src/storage/](common/src/storage/): Queues and storage components.
  - [src/connection/](common/src/connection/): Connection and routing components.
  - [sv/TESTER.sv](common/sv/TESTER.sv): Shared verification component.
  - [tb/](common/tb/): Shared testbench examples.
- [U200 Tcl scripts](ddr/) recreate the DDR4 controller, ILA and VIO.
- [Board measurements](ddr/results/U200_results.csv) cover 12 configurations.

- [ddr/constraints/](ddr/constraints/): Board constraints.
  - [u200_board_clock.xdc](ddr/constraints/u200_board_clock.xdc): Differential board clock pins and input clock timing.
  - [u200_clock_route.xdc](ddr/constraints/u200_clock_route.xdc): Implementation clock-routing constraint.
- [.gitignore](.gitignore): Excludes generated RTL, build caches, and FPGA build products from normal Git tracking.

## DDR example project

### Workflow

Vivado 2025.1 generated output products for all three IPs in a fresh U200 project using the Tcl files below. The clean build passed Vivado syntax checking and 15 synthetic AXI simulation cases. These tests check functional behavior and counters. Synthesis, implementation, timing closure and board testing of the rebuilt design remain unverified.

To repeat these checks after step 4, run the following from the repository root with Vivado 2025.1 on PATH. The simulation script expects the installation under /tools/Xilinx/2025.1/Vivado. The Tcl script creates a separate project in ./project, so use a fresh directory without an existing project there.

```bash
python3 ddr/verify_perf_modes.py
vivado -mode batch -source ddr/verify_release.tcl
```

Look for U200_MODES_SIM_PASS cases=15 and CHECK_COMPLETE and review the Vivado log for errors.

#### 1. Prepare the tools

Install the tool versions listed above and ensure Java, Mill, and Python are available in the Linux terminal:

```bash
java -version
mill --version
python3 --version
```

Vivado must include support for the target FPGA:

```text
xcu200-fsgd2104-2-e
```

#### 2. Download the hardware repository

Create a workspace and clone the repository:

```bash
mkdir -p ~/ddr_projects
cd ~/ddr_projects
git clone https://github.com/wangzifan569/ddr-hardware.git
cd ddr-hardware
```

Access to the private repository requires GitHub authentication.

The repository includes the shared `common/` sources, so a separate submodule download is not required.

#### 3. Check the generation configuration

The repository already includes `config.json`:

```json
{
  "ddr": {
    "destIPRepoPath": "generated/ip",
    "destSrcPath": "generated/rtl",
    "moniterDelay": 6,
    "projectGeneration": "ultrascale"
  }
}
```

- `destSrcPath` specifies the destination for processed RTL.
- `moniterDelay` configures the ILA input pipeline stages when generating debug IP Tcl.
- `projectGeneration` selects the FPGA generation used by the script.
- `destIPRepoPath` is retained by the configuration interface; the current script does not automatically import or generate Vivado IP at this path.

Paths are relative to the directory from which the script is run. Run the generation commands from the repository root.

Create the output directories:

```bash
mkdir -p generated/ip generated/rtl
```

#### 4. Generate the SystemVerilog

Run:

```bash
python3 postElaborating.py ddr DDRU200Top -t -p
```

The script invokes the Mill `ddr.run` target with `DDRU200Top` as the generation argument.

- Chisel elaboration output is written under `Verilog/`.
- Processed RTL is written under `generated/rtl/`.
- `-p` enables post-processing, including debug wrapper generation.
- `-t` prints the debug IP creation Tcl commands.

Check the command output for compilation errors and confirm that the processed `DDRU200Top.sv` has been generated before continuing.

Use the processed RTL for board integration so that the required debug wrappers are included.

#### 5. Create the Vivado project

Open Vivado **2025.1** and create an **RTL Project**.

Use the following settings:

| Setting | Value |
| --- | --- |
| Project name | `u200_board_test` |
| Example project location | `~/ddr_projects/vivado/` |
| FPGA part | `xcu200-fsgd2104-2-e` |
| Board part | `xilinx.com:au200:part0:1.3` |
| Top module | `U200BoardTop` |

Set the project board part before importing the IP configurations:

```tcl
set_property board_part xilinx.com:au200:part0:1.3 [current_project]
```

Selecting only the FPGA part is insufficient for the supplied board-dependent MIG configuration.

Keep the Vivado project separate from the source repository.

Add the processed RTL from `generated/rtl/` and the board wrapper:

```text
ddr/U200BoardTop.sv
```

Include any additional RTL files required by the generated design. Avoid adding both the unprocessed and processed versions of the same module.

#### 6. Recreate the IP

In the Vivado Tcl console, set the repository path and run these commands once in the new project. Use the supplied scripts even if Python also printed debug commands. Creating the same module twice causes a conflict.

```tcl
set repo /path/to/ddr-hardware
set_property BOARD_PART xilinx.com:au200:part0:1.3 [current_project]
source [file join $repo ddr create_ila.tcl]
source [file join $repo ddr create_vio.tcl]
source [file join $repo ddr create_ddr4.tcl]
report_ip_status
generate_target all [get_ips]
```

#### 7. Add the constraints and set the top module

Add the following files through **Add Sources → Add or Create Constraints**:

```text
ddr/constraints/u200_board_clock.xdc
ddr/constraints/u200_clock_route.xdc
```

Use these constraint settings:

| File | Synthesis | Implementation |
| --- | --- | --- |
| `u200_board_clock.xdc` | Enabled | Enabled |
| `u200_clock_route.xdc` | Disabled | Enabled |

The board clock file assigns the differential clock ports to `AY37` and `AY38` and specifies a period of `3.333333 ns`, approximately 300 MHz.

The routing constraint refers to:

```text
dut/DDR0/DDR0_io_ref_clk
```

Confirm that this hierarchy exists in the design used for implementation.

Set `U200BoardTop` as the top module and check the source hierarchy for missing modules or unresolved IP.

Use the supplied board clock constraint for this design. Do not add the old example-design 100 MHz clock constraint to the same input port.

#### 8. Generate the bitstream

After resolving source, IP, and constraint issues:

1. Run synthesis.
2. Run implementation.
3. Review timing and design rule reports.
4. Generate the bitstream.

Resolve critical warnings and timing failures before treating the build as ready for board testing.

Keep the generated `.bit` file and its matching `.ltx` debug probe file together. These build products are excluded by `.gitignore`.

### Board verification

Program the U200 through Vivado Hardware Manager using the bitstream and its matching `.ltx` debug probe file.

#### VIO controls

The `vio_u200_control_inner` instance provides five outputs:

| VIO port | Signal | Function |
| --- | --- | --- |
| `probe_out0` | `runEnable` | `0`: hold the performance test in reset; `1`: enable the test |
| `probe_out1` | `resetDDR` | `1`: assert DDR controller reset; `0`: release manual reset |
| `probe_out2` | `burstSelect` | 2 bits, burst bytes = 64 × 2^index (0–3) |
| `probe_out3` | `strideSelect` | 4 bits, stride bytes = 64 × 2^index (0–10) |
| `probe_out4` | `modeSelect` | 0 mixed, 1 read, 2 write |

Set all selectors while runEnable is low and keep them stable during the run. Commit each VIO output change to the device. Editing a displayed value alone may not apply it.

The run signal passes through two synchronization stages in the DDR user clock domain before reaching the test logic.

#### ILA status signals

The `ila_u200_status_inner` instance uses the DDR user clock and captures the following signals:

| ILA port | Signal | Width |
| --- | --- | --- |
| `probe0` | `calib_complete` | 1 bit |
| `probe1` | `user_rst` | 1 bit |
| `probe2` | `runSync` | 1 bit |
| `probe3` | `done` | 1 bit |
| `probe4` | `failed` | 1 bit |
| `probe5` | `report` | 1 bit |
| `probe6` | `writeCycles` | 64 bits |
| `probe7` | `readCycles` | 64 bits |
| `probe8` | `burstBytes` | 32 bits |
| `probe9` | `strideBytes` | 32 bits |
| `probe10` | `totalBeats` | 32 bits |
| `probe11` | `readTransactions` | 32 bits |
| `probe12` | `readLatencySum` | 64 bits |
| `probe13` | `readServiceSum` | 64 bits |
| `probe14` | `testMode` | 2 bits |

The supplied ILA configuration uses a capture depth of 1024 samples and six input pipeline stages. Allow for this observation latency when interpreting captured transitions.

#### Run a test

1. Set `runEnable = 0` and `resetDDR = 0`, and commit the VIO outputs.
2. To reset the DDR controller, set `resetDDR = 1` and commit, then set it back to `0` and commit.
3. Wait for DDR calibration. Use an immediate ILA capture to confirm `calib_complete = 1` and `user_rst = 0`. The ILA uses the DDR user clock, so capture availability depends on that clock being active.
4. Configure the ILA trigger for `done` (`probe3`) equal to `1`. Place the trigger near the middle of the capture window to retain samples around completion.
5. Arm the ILA before starting the test.
6. Set `runEnable = 1` and commit. After synchronization, the performance test is released from reset.
7. Wait for the ILA trigger and inspect the captured status and counters.
8. Keep `runEnable = 1` while inspecting and exporting the results. Setting it to `0` resets the performance test logic.

A successful completed test should show:

```text
calib_complete = 1
user_rst       = 0
runSync        = 1
done           = 1
failed         = 0
```

`report` may be a pulse rather than a persistent completion flag. A later sample with `report = 0` alone does not indicate failure.

Export the ILA capture as CSV. Analysis scripts and recorded results are available in [ddr-software](https://github.com/wangzifan569/ddr-software).

#### Repeat a test

Set `runEnable = 0` and commit to reset the performance test. Re-arm the ILA, then set `runEnable = 1` and commit to start another run.

A DDR controller reset is not required for every repeat while calibration remains complete and the controller is operating normally.

### U200 board measurements

[Results](ddr/results/U200_results.csv) include mixed, read-only and write-only measurements for 256 and 512 byte bursts. Each burst size uses a matching stride and a 65536 byte stride. All 12 rows come from ILA CSV captures. GBps300MHz gives combined bandwidth in GB/s. The baseline column uses the earlier run and deltaPercent gives the percentage change. Rates and times assume 300 MHz. Empty latency fields indicate no measured reads. See [capture helpers](ddr/results/U200_capture.tcl) for the hardware manager procedure.

Run only on an idle, dedicated test board. Tests write DDR memory. In Vivado Hardware Manager, verify the target and MIG calibration. From the repository root in the Tcl Console, run the following commands one at a time. Replace TARGET_PATH with the exact target printed by the first command after checking the board identity.

```tcl
current_hw_target
source ddr/results/U200_capture.tcl
u200_capture [file join [pwd] captures_[clock seconds]] {TARGET_PATH} 1 12
```

Use the original probe order and HEX or UNSIGNED display. The helper saves raw captures and a verification log. The summary CSV is prepared separately.

## Acknowledgements

This project builds on the following codebases:

- [lbx1282/ddr](https://github.com/lbx1282/ddr): Original DDR project used as the starting point for this work.
- [carlzhang4/common](https://github.com/carlzhang4/common): Shared Chisel components included in the `common/` directory.
- [RC4ML/chisel-template](https://github.com/RC4ML/chisel-template): Chisel project template and build infrastructure.




