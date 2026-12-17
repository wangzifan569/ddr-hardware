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
            stage.execute(arr,Seq(ChiselGeneratorAnnotation(() => new DDRU200Top()),dir))
            // Keep the board-specific Vivado settings in one place.
            val ipTcl = """# Source this file once in a fresh Vivado 2025.1 U200 project.
if {![llength [get_projects -quiet]]} {error "Open the U200 project first"}
set u200_dir [file normalize [file join [file dirname [info script]] .. ddr]]
set u200_ips {ila_u200_status_inner vio_u200_control_inner DDR4_mig_blackbox}
set u200_files {create_ila.tcl create_vio.tcl create_ddr4.tcl}
foreach name $u200_ips script $u200_files {
    if {![file isfile [file join $u200_dir $script]]} {error "Missing $script"}
    if {[llength [get_ips -quiet $name]]} {error "IP already exists: $name"}
}
set_property BOARD_PART xilinx.com:au200:part0:1.3 [current_project]
foreach name $u200_ips script $u200_files {
    source [file join $u200_dir $script]
    if {![llength [get_ips -quiet $name]]} {error "Failed to create $name"}
}
report_ip_status
generate_target all [get_ips $u200_ips]
"""
            java.nio.file.Files.write(java.nio.file.Paths.get("Verilog", "DDRU200Top_ips.tcl"),
              ipTcl.getBytes(java.nio.charset.StandardCharsets.UTF_8))
            ()
        case "DDRTOP" => stage.execute(arr,Seq(ChiselGeneratorAnnotation(() => new DDRTOP()),dir))
		case _ => println("Module match failed!")
	}
}
