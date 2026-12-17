package project_foo
import chisel3._
import chisel3.util._
import chisel3.stage.{ChiselGeneratorAnnotation, ChiselStage}
import firrtl.options.TargetDirAnnotation
import ddr._
//import qdma._

object elaborate extends App {
	println("Generating a %s class".format(args(0)))
	val stage	= new chisel3.stage.ChiselStage
	val arr		= Array("-X", "sverilog", "--full-stacktrace")
	val dir 	= TargetDirAnnotation("Verilog")

	args(0) match{
		case "DDRU200Top" =>
            val ilaStages = args.lift(1).map(_.toInt).getOrElse(6)
            require(ilaStages >= 0, "ILA pipeline stages must be non-negative")
            stage.execute(arr,Seq(ChiselGeneratorAnnotation(() => new DDRU200Top()),dir))
            // Keep the board-specific Vivado settings in one place.
            val ipTcl = """# Self-contained IP setup for a new Vivado 2025.1 U200 project.
if {![llength [get_projects -quiet]]} {error "Open a U200 project first"}
if {[version -short] ne "2025.1"} {error "Use Vivado 2025.1"}
set u200_ips {ila_u200_status_inner vio_u200_control_inner DDR4_mig_blackbox}
foreach name $u200_ips {
    if {[llength [get_ips -quiet $name]]} {error "IP already exists: $name"}
}
foreach core {ila:6.2 vio:3.0 ddr4:2.2} {
    if {![llength [get_ipdefs -all -quiet xilinx.com:ip:$core]]} {error "Missing $core"}
}
set_property BOARD_PART xilinx.com:au200:part0:1.3 [current_project]

# CREATE IP ila_u200_status_inner
##################################################################

set ila_u200_status_inner [create_ip -name ila -vendor xilinx.com -library ip -version 6.2 -module_name ila_u200_status_inner]

# User Parameters
set_property -dict [list \
  CONFIG.C_DATA_DEPTH {1024} \
  CONFIG.C_INPUT_PIPE_STAGES {@ILA_STAGES@} \
  CONFIG.C_NUM_OF_PROBES {15} \
  CONFIG.C_PROBE0_WIDTH {1} \
  CONFIG.C_PROBE10_WIDTH {32} \
  CONFIG.C_PROBE11_WIDTH {32} \
  CONFIG.C_PROBE12_WIDTH {64} \
  CONFIG.C_PROBE13_WIDTH {64} \
  CONFIG.C_PROBE14_WIDTH {2} \
  CONFIG.C_PROBE1_WIDTH {1} \
  CONFIG.C_PROBE2_WIDTH {1} \
  CONFIG.C_PROBE3_WIDTH {1} \
  CONFIG.C_PROBE4_WIDTH {1} \
  CONFIG.C_PROBE5_WIDTH {1} \
  CONFIG.C_PROBE6_WIDTH {64} \
  CONFIG.C_PROBE7_WIDTH {64} \
  CONFIG.C_PROBE8_WIDTH {32} \
  CONFIG.C_PROBE9_WIDTH {32} \
] [get_ips ila_u200_status_inner]

# Runtime Parameters
set_property -dict {
  GENERATE_SYNTH_CHECKPOINT {1}
} $ila_u200_status_inner

##################################################################


# CREATE IP vio_u200_control_inner
##################################################################

set vio_u200_control_inner [create_ip -name vio -vendor xilinx.com -library ip -version 3.0 -module_name vio_u200_control_inner]

# User Parameters
set_property -dict [list \
  CONFIG.C_NUM_PROBE_IN {0} \
  CONFIG.C_NUM_PROBE_OUT {5} \
  CONFIG.C_PROBE_OUT0_INIT_VAL {0x0} \
  CONFIG.C_PROBE_OUT0_WIDTH {1} \
  CONFIG.C_PROBE_OUT1_INIT_VAL {0x0} \
  CONFIG.C_PROBE_OUT1_WIDTH {1} \
  CONFIG.C_PROBE_OUT2_WIDTH {2} \
  CONFIG.C_PROBE_OUT3_WIDTH {4} \
  CONFIG.C_PROBE_OUT4_WIDTH {2} \
] [get_ips vio_u200_control_inner]

# Runtime Parameters
set_property -dict {
  GENERATE_SYNTH_CHECKPOINT {1}
} $vio_u200_control_inner

##################################################################


# CREATE IP DDR4_mig_blackbox
##################################################################

set DDR4_mig_blackbox [create_ip -name ddr4 -vendor xilinx.com -library ip -version 2.2 -module_name DDR4_mig_blackbox]

# User Parameters
set_property -dict [list \
  CONFIG.ADDN_UI_CLKOUT1_FREQ_HZ {100} \
  CONFIG.C0.DDR4_AUTO_AP_COL_A3 {false} \
  CONFIG.C0.DDR4_AxiSelection {true} \
  CONFIG.C0.DDR4_CLKFBOUT_MULT {15} \
  CONFIG.C0.DDR4_DIVCLK_DIVIDE {3} \
  CONFIG.C0.DDR4_Mem_Add_Map {ROW_COLUMN_BANK} \
  CONFIG.C0.DDR4_Specify_MandD {true} \
  CONFIG.C0_DDR4_BOARD_INTERFACE {ddr4_sdram_c0} \
  CONFIG.System_Clock {No_Buffer} \
] [get_ips DDR4_mig_blackbox]

# Runtime Parameters
set_property -dict {
  GENERATE_SYNTH_CHECKPOINT {1}
} $DDR4_mig_blackbox

##################################################################
foreach name $u200_ips {
    set obj [get_ips -quiet $name]
    if {[llength $obj] != 1 || [get_property IS_LOCKED $obj]} {error "Missing or locked IP: $name"}
}
report_ip_status
generate_target all [get_ips $u200_ips]
"""
            java.nio.file.Files.write(java.nio.file.Paths.get("Verilog", "DDRU200Top_ips.tcl"),
              ipTcl.replace("@ILA_STAGES@", ilaStages.toString).getBytes(java.nio.charset.StandardCharsets.UTF_8))
            ()
        case "DDRTOP" => stage.execute(arr,Seq(ChiselGeneratorAnnotation(() => new DDRTOP()),dir))
		case _ => println("Module match failed!")
	}
}

