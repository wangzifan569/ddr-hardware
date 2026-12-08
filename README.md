# DDR Hardware

Chisel-based DDR4 performance testing hardware for the AMD Alveo U200.

This repository contains the hardware sources, board wrapper, constraints, and Vivado IP configurations. Data analysis scripts and experiment results are maintained in [ddr-software](https://github.com/wangzifan569/ddr-software).

## Contents

- [Environment](#environment)
- [Repository Structure](#repository-structure)
- [Generate RTL](#generate-rtl)
- [Vivado Integration](#vivado-integration)
- [Board Experiments](#board-experiments)
- [Acknowledgements](#acknowledgements)

## Environment

The original development environment uses:

| Tool | Version |
| --- | --- |
| Java | OpenJDK 11.0.33.1 |
| Mill | 0.9.12 |
| Python | 3.10.12 |
| Vivado | 2025.1 |
| Scala | 2.12.13 |
| Chisel | 3.4.4 |

Target board: Alveo U200.

Target FPGA part: `xcu200-fsgd2104-2-e`.

The Scala and Chisel versions are specified in `build.sc`.

## Repository Structure

```text
ddr-hardware/
├── common/                     # Shared Chisel modules
├── constraints/
│   ├── u200_board_clock.xdc
│   └── u200_clock_route.xdc
├── ddr/
│   ├── src/                    # DDR controller integration and test logic
│   └── U200BoardTop.sv          # Board-level wrapper
├── ip/
│   ├── DDR4_mig_blackbox/       # DDR4 controller configuration
│   ├── ila_u200_status_inner/   # Status capture configuration
│   └── vio_u200_control_inner/  # Runtime control configuration
├── .gitignore
├── build.sc
├── config.json
└── postElaborating.py
```

## Generate RTL

Run the following commands from the repository root on Linux, with Java, Mill, and Python available:

```bash
mkdir -p generated/ip generated/rtl
python3 postElaborating.py ddr DDRU200Top -p -t
```

The script invokes Mill to elaborate `DDRU200Top`, processes the generated SystemVerilog, and adds the debug wrappers described by the design.

- `Verilog/` contains the elaboration output.
- `generated/rtl/` receives the processed RTL according to `config.json`.
- `-p` enables post-processing.
- `-t` prints the debug IP creation Tcl commands.

Printing Tcl commands does not execute them in Vivado.

The repository configuration uses relative output paths:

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

The spelling `moniterDelay` follows the existing script interface.

## Vivado Integration

The board-level top module is `U200BoardTop`, which instantiates `DDRU200Top`.

The hardware integration uses:

- Processed `DDRU200Top` RTL and its required modules.
- `ddr/U200BoardTop.sv`.
- The DDR4 MIG, ILA, and VIO IP configurations under `ip/`.
- `constraints/u200_board_clock.xdc`.
- `constraints/u200_clock_route.xdc`.

The board clock constraint specifies an approximately 300 MHz differential input clock. The clock-routing constraint is intended for implementation.

The XCI files were copied from the working board project. They may retain generated-output paths from that project; review these paths when importing the IP into a new Vivado project and regenerate the required output products.

The original board project has been tested on hardware. A clean build using only this reorganized repository has not yet been validated, and an automated Vivado project recreation script is not currently included.

## Board Experiments

The recorded board experiments use the RCB address mapping with:

- 512-byte bursts.
- 512 bursts per direction.
- Strides of 512 bytes and 65536 bytes.
- Mixed read/write traffic with data verification.

Board captures, bandwidth calculations, and plotting instructions are available in [ddr-software](https://github.com/wangzifan569/ddr-software).

Generated bitstreams, debug probe files, build caches, and implementation checkpoints are excluded from this repository.

## Acknowledgements

This project builds on the existing DDR project and shared Chisel hardware library. Original source notices and attribution should be retained.
