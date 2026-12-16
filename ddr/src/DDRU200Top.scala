package ddr

import chisel3._
import chisel3.util._
import common._

class vio_u200_control(signals: Seq[Data]) extends BaseVIO(signals) {
  override def desiredName: String = "vio_u200_control"
}

class ila_u200_status(signals: Seq[Data]) extends BaseILA(signals) {
  override def desiredName: String = "ila_u200_status"
}

class DDRU200Top extends RawModule {
  val ddr_pin = IO(new DDRPin())

  val DDR0 = Module(new DDRU200Driver(ENABLE_AXI_CTRL = false))
  DDR0.io.ddrpin <> ddr_pin
  val refClock = DDR0.io.ref_clk

  val runEnable = Wire(UInt(1.W))
  val resetDDR = Wire(UInt(1.W))
  val modeSelect = Wire(UInt(2.W))
  val burstSelect = Wire(UInt(2.W))
  val strideSelect = Wire(UInt(4.W))
  val vio_u200_control =
    Module(new vio_u200_control(Seq(runEnable, resetDDR, burstSelect, strideSelect, modeSelect)))
  vio_u200_control.connect(refClock)

  val powerReset = withClockAndReset(refClock, false.B) {
    val counter = RegInit(0.U(20.W))
    when(!counter.andR) {
      counter := counter + 1.U
    }
    !counter.andR
  }
  DDR0.io.sys_rst := powerReset || resetDDR.asBool

  val userClock = DDR0.io.user_clk
  val userReset = DDR0.io.user_rst.asBool

  val runSync = withClockAndReset(userClock, userReset) {
    val first = RegNext(runEnable.asBool, false.B)
    RegNext(first, false.B)
  }

  // Set parameters while runEnable=0, then leave them stable.
  // The bundled configuration settles before runEnable is asserted.
  val configSync = withClockAndReset(userClock, userReset) {
    val first = RegNext(Cat(modeSelect, strideSelect, burstSelect), 0.U(8.W))
    RegNext(first, 0.U(8.W))
  }

  val perf = withClockAndReset(userClock, userReset || !runSync) {
    Module(new DDRU200Perf)
  }
  perf.io.modeSelect := configSync(7, 6)
  perf.io.burstSelect := configSync(1, 0)
  perf.io.strideSelect := configSync(5, 2)
  perf.io.axi <> DDR0.io.axi

  val ila_u200_status = Module(new ila_u200_status(Seq(
    DDR0.io.calib_complete,
    DDR0.io.user_rst,
    runSync,
    perf.io.done,
    perf.io.failed,
    perf.io.report,
    perf.io.writeCycles,
    perf.io.readCycles,
    perf.io.burstBytes,
    perf.io.strideBytes,
    perf.io.totalBeats,
    perf.io.readTransactions,
    perf.io.readLatencySum,
    perf.io.readServiceSum,
    perf.io.testMode
  )))
  ila_u200_status.connect(userClock)
}
