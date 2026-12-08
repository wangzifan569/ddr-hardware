package ddr

import chisel3._
import chisel3.util._
import javax.swing.InputMap
import common._
import common.storage._
import common.axi._
import common.ToZero
import chisel3.experimental.{DataMirror, requireIsChiselType,Analog}
import chisel3.experimental.{withClock, withReset, withClockAndReset}

class DDRTOP extends RawModule {
    /////////ddr0 input clock
    val ddr0_sys_100M_p=IO(Input(Clock()))   
    val ddr0_sys_100M_n=IO(Input(Clock()))                    
    val ddr_pin     = IO(new DDRPin())
    ///////////ddr0 PHY interface  
    // val clkp=BUFG(ddr0_sys_100M_p)
    // val clkn=BUFG(ddr0_sys_100M_n)
    val sysClk =  IBUFDS(ddr0_sys_100M_p,ddr0_sys_100M_n)
    val myclk=BUFG(sysClk)
    val ilaclock=BUFG(myclk)
    val DDR0 = Module(new DDR_DRIVER(ENABLE_AXI_CTRL		=false))
    DDR0.getTCL();
    //val testFSM = withClockAndReset(sysClk, false.B){Module(new(ddrFSM))}
    val rst=Wire(UInt(1.W))
    val clk=Wire(Clock())

    /*			DDR0 INTERFACE		*/
    /////   ILA


    ///
    // DDR0.io.ddr0_sys_100M_p           :=ddr0_sys_100M_p
    // DDR0.io.ddr0_sys_100M_n            :=ddr0_sys_100M_n
    //DDR0.io.ddriver_clk:=myclk
    DDR0.io.ddrpin<>ddr_pin
    clk:=DDR0.io.user_clk
    rst:=DDR0.io.user_rst
    // AXI is driven by the simulation benchmark below.
    //axi_ctrl<>DDR0.io.axi_ctrl


  val test_done = IO(Output(Bool()))
  val test_failed = IO(Output(Bool()))
  val perf = withClockAndReset(clk, rst.asBool) { Module(new DDRSeqPerf) }
  perf.io.axi <> DDR0.io.axi
  test_done := perf.io.done
  test_failed := perf.io.failed
}
