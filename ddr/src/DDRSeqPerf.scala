package ddr

import chisel3._
import chisel3.util._
import common.axi._

// Concurrent sweep: prefill A, read A while writing B, verify B, report.
// B=64,128,256,512; S=64..65536; no deliberate backpressure.
// Mapping is selected in the MIG IP, not by changing the plot label.
// N=512 logical transactions per point. W=256 MiB address wrap window.
class DDRSeqPerf extends Module {
  val io = IO(new Bundle {
    val axi = new AXI(34, 512, 4, 0, 8)
    val done = Output(Bool())
    val failed = Output(Bool())
    val report = Output(Bool())
    val pressure = Output(Bool())
    val writeCycles = Output(UInt(64.W))
    val readCycles = Output(UInt(64.W))
    val writeLatencySum = Output(UInt(64.W))
    val readLatencySum = Output(UInt(64.W))
    val readServiceSum = Output(UInt(64.W))
    val awStalls = Output(UInt(64.W))
    val wStalls = Output(UInt(64.W))
    val bStalls = Output(UInt(64.W))
    val arStalls = Output(UInt(64.W))
    val rStalls = Output(UInt(64.W))
    val strideBytes = Output(UInt(32.W))
    val burstBytes = Output(UInt(32.W))
    val totalBeats = Output(UInt(32.W))
    val readTransactions = Output(UInt(32.W))
  })
  dontTouch(io)
  val bursts = 512
  val smokeTest = false // Set false with TB SMOKE_TEST=0 after the two-point trial.
  val init :: prefill :: mixedInit :: mixed :: verifyInit :: verify :: report :: advance :: done :: Nil = Enum(9)
  val state = RegInit(init)
  val burstIndex = RegInit((if (smokeTest) 3 else 0).U(2.W))
  val strideIndex = RegInit((if (smokeTest) 3 else 0).U(4.W))
  val beats = (1.U(32.W) << burstIndex)(31, 0)
  val burstBytes = (64.U(32.W) << burstIndex)(31, 0)
  val strideBytes = (64.U(32.W) << strideIndex)(31, 0)
  val totalBeats = bursts.U * beats
  val writeFailed = RegInit(false.B)
  val readFailed = RegInit(false.B)
  val failed = writeFailed || readFailed
  val overlapCycles = RegInit(0.U(64.W))
  val time = RegInit(0.U(64.W))
  time := time + 1.U
  val phaseStart = RegInit(0.U(64.W))
  val writeCycles = RegInit(0.U(64.W))
  val readCycles = RegInit(0.U(64.W))
  val awCount = RegInit(0.U(32.W))
  val wCount = RegInit(0.U(32.W))
  val bCount = RegInit(0.U(32.W))
  val arCount = RegInit(0.U(32.W))
  val rCount = RegInit(0.U(32.W))
  val rTransactions = RegInit(0.U(32.W))
  val awStalls = RegInit(0.U(64.W))
  val wStalls = RegInit(0.U(64.W))
  val bStalls = RegInit(0.U(64.W))
  val arStalls = RegInit(0.U(64.W))
  val rStalls = RegInit(0.U(64.W))

  // Each stream walks the same logical requests independently.
  // A logical request may need two AXI bursts to obey the 4 KiB rule.
  val awLogical = RegInit(0.U(32.W))
  val awOffset = RegInit(0.U(32.W))
  val wLogical = RegInit(0.U(32.W))
  val wOffset = RegInit(0.U(32.W))
  val wSegmentBeat = RegInit(0.U(32.W))
  val arLogical = RegInit(0.U(32.W))
  val arOffset = RegInit(0.U(32.W))
  val rLogical = RegInit(0.U(32.W))
  val rOffset = RegInit(0.U(32.W))
  val rSegmentBeat = RegInit(0.U(32.W))

  def address(logical: UInt, offset: UInt): UInt = {
    val base = (logical * strideBytes) & "h0fffffff".U
    (base + offset * 64.U).pad(34)
  }
  def segmentLength(logical: UInt, offset: UInt): UInt = {
    val addr = address(logical, offset)
    val pageRemaining = 64.U(32.W) - addr(11, 6)
    val remaining = beats - offset
    Mux(remaining < pageRemaining, remaining, pageRemaining)
  }
  // The same address always has the same data, including overlapping writes.
  def dataAt(addr: UInt): UInt = Fill(8, ((addr >> 6) + 0x1234.U).pad(64))
  val awLength = segmentLength(awLogical, awOffset)
  val wLength = segmentLength(wLogical, wOffset)
  val arLength = segmentLength(arLogical, arOffset)
  val rLength = segmentLength(rLogical, rOffset)

  // Separate 256 MiB windows prevent mixed reads/writes from racing.
  val writeBase = Mux(state === prefill, 0.U(34.W), "h10000000".U(34.W))
  val readBase = Mux(state === verify, "h10000000".U(34.W), 0.U(34.W))
  val writing = state === prefill || state === mixed
  val reading = state === mixed || state === verify
  val awAddress = writeBase + address(awLogical, awOffset)
  val wAddress = writeBase + address(wLogical, wOffset) + wSegmentBeat * 64.U
  val arAddress = readBase + address(arLogical, arOffset)
  val rAddress = readBase + address(rLogical, rOffset) + rSegmentBeat * 64.U
  io.axi.init()
  io.axi.aw.valid := writing && awLogical < bursts.U
  io.axi.aw.bits.addr := awAddress
  io.axi.aw.bits.len := awLength - 1.U
  io.axi.aw.bits.size := 6.U
  io.axi.aw.bits.id := 0.U
  io.axi.w.valid := writing && wLogical < bursts.U
  io.axi.w.bits.data := dataAt(wAddress)
  io.axi.w.bits.strb := "hffffffffffffffff".U
  io.axi.w.bits.last := wSegmentBeat === wLength - 1.U
  io.axi.b.ready := writing
  io.axi.ar.valid := reading && arLogical < bursts.U
  io.axi.ar.bits.addr := arAddress
  io.axi.ar.bits.len := arLength - 1.U
  io.axi.ar.bits.size := 6.U
  io.axi.ar.bits.id := 0.U
  io.axi.r.ready := reading

  for (channel <- Seq(io.axi.aw, io.axi.w, io.axi.ar)) {
    val stalled = RegNext(channel.valid && !channel.ready, false.B)
    val previous = RegNext(channel.bits.asUInt)
    when(stalled) {
      assert(channel.valid, "AXI VALID dropped while stalled")
      assert(channel.bits.asUInt === previous, "AXI payload changed while stalled")
    }
  }
  when(io.axi.aw.valid) {
    assert(io.axi.aw.bits.addr(11, 0) +& (awLength * 64.U) <= 4096.U,
      "AW crosses 4 KiB")
  }
  when(io.axi.ar.valid) {
    assert(io.axi.ar.bits.addr(11, 0) +& (arLength * 64.U) <= 4096.U,
      "AR crosses 4 KiB")
  }
  when(state === mixed && io.axi.aw.valid && !io.axi.aw.ready) { awStalls := awStalls + 1.U }
  when(state === mixed && io.axi.w.valid && !io.axi.w.ready) { wStalls := wStalls + 1.U }
  when(state === mixed && io.axi.ar.valid && !io.axi.ar.ready) { arStalls := arStalls + 1.U }
  when(state === mixed && io.axi.b.valid && !io.axi.b.ready) { bStalls := bStalls + 1.U }
  when(state === mixed && io.axi.r.valid && !io.axi.r.ready) { rStalls := rStalls + 1.U }

  when(io.axi.aw.fire()) {
    awCount := awCount + 1.U
    when(awOffset + awLength === beats) {
      awLogical := awLogical + 1.U; awOffset := 0.U
    }.otherwise { awOffset := awOffset + awLength }
  }
  when(io.axi.w.fire()) {
    wCount := wCount + 1.U
    when(wSegmentBeat === wLength - 1.U) {
      wSegmentBeat := 0.U
      when(wOffset + wLength === beats) {
        wLogical := wLogical + 1.U; wOffset := 0.U
      }.otherwise { wOffset := wOffset + wLength }
    }.otherwise { wSegmentBeat := wSegmentBeat + 1.U }
  }
  when(io.axi.ar.fire()) {
    arCount := arCount + 1.U
    when(arOffset + arLength === beats) {
      arLogical := arLogical + 1.U; arOffset := 0.U
    }.otherwise { arOffset := arOffset + arLength }
  }
  when(io.axi.r.fire()) {
    assert(rTransactions < arCount, "R without accepted AR")
    val expected = dataAt(rAddress)
    readFailed := readFailed || io.axi.r.bits.data =/= expected ||
      io.axi.r.bits.resp =/= 0.U || io.axi.r.bits.id =/= 0.U ||
      io.axi.r.bits.last.asBool =/= (rSegmentBeat === rLength - 1.U)
    rCount := rCount + 1.U
    when(rSegmentBeat === rLength - 1.U) {
      rTransactions := rTransactions + 1.U
      rSegmentBeat := 0.U
      when(rOffset + rLength === beats) {
        rLogical := rLogical + 1.U; rOffset := 0.U
      }.otherwise { rOffset := rOffset + rLength }
    }.otherwise { rSegmentBeat := rSegmentBeat + 1.U }
  }

  when(io.axi.b.fire()) {
    assert(bCount < awCount, "B without accepted AW")
    writeFailed := writeFailed || io.axi.b.bits.resp =/= 0.U || io.axi.b.bits.id =/= 0.U
    bCount := bCount + 1.U
  }
  when(state === mixed && awCount > bCount && arCount > rTransactions) {
    overlapCycles := overlapCycles + 1.U
  }
  switch(state) {
    is(init) {
      awLogical := 0.U; awOffset := 0.U
      wLogical := 0.U; wOffset := 0.U; wSegmentBeat := 0.U
      arLogical := 0.U; arOffset := 0.U
      rLogical := 0.U; rOffset := 0.U; rSegmentBeat := 0.U
      awCount := 0.U; wCount := 0.U; bCount := 0.U
      arCount := 0.U; rCount := 0.U; rTransactions := 0.U
      writeCycles := 0.U; readCycles := 0.U
      overlapCycles := 0.U
      state := prefill
    }
    is(prefill) {
      when(awLogical === bursts.U && wLogical === bursts.U && bCount === awCount) {
        assert(wCount === totalBeats, "Incorrect prefill count")
        state := mixedInit
      }
    }
    is(mixedInit) {
      awLogical := 0.U; awOffset := 0.U
      wLogical := 0.U; wOffset := 0.U; wSegmentBeat := 0.U
      arLogical := 0.U; arOffset := 0.U
      rLogical := 0.U; rOffset := 0.U; rSegmentBeat := 0.U
      awCount := 0.U; wCount := 0.U; bCount := 0.U
      arCount := 0.U; rCount := 0.U; rTransactions := 0.U
      awStalls := 0.U; wStalls := 0.U; bStalls := 0.U
      arStalls := 0.U; rStalls := 0.U
      phaseStart := time + 1.U
      state := mixed
    }
    is(mixed) {
      // Include the final B response and final read beat in the common interval.
      val writeFinished = awLogical === bursts.U && wLogical === bursts.U &&
        (bCount === awCount || (io.axi.b.fire() && bCount + 1.U === awCount))
      val readFinished = arLogical === bursts.U &&
        (rLogical === bursts.U || (io.axi.r.fire() && rCount === totalBeats - 1.U))
      when(writeFinished && readFinished) {
        writeCycles := time - phaseStart + 1.U
        readCycles := time - phaseStart + 1.U
        assert(overlapCycles =/= 0.U, "No simultaneous outstanding reads and writes")
        assert(!failed, "Mixed data/response error")
        state := verifyInit
      }
    }
    is(verifyInit) {
      assert(awCount === bCount && arCount === rTransactions && awCount === arCount,
        "Incorrect mixed physical counts")
      assert(wCount === totalBeats && rCount === totalBeats, "Incorrect mixed beat counts")
      arLogical := 0.U; arOffset := 0.U
      rLogical := 0.U; rOffset := 0.U; rSegmentBeat := 0.U
      arCount := 0.U; rCount := 0.U; rTransactions := 0.U
      state := verify
    }
    is(verify) {
      when(arLogical === bursts.U && rLogical === bursts.U) { state := report }
    }
    is(report) {
      assert(!failed, "Data or response check failed")
      assert(awCount === bCount && arCount === rTransactions && awCount === arCount,
        "Incorrect verified physical counts")
      assert(wCount === totalBeats && rCount === totalBeats, "Incorrect beat counts")
      state := advance
    }
    is(advance) {
      if (smokeTest) {
        when(strideIndex === 3.U) { strideIndex := 10.U; state := init }
          .otherwise { state := done }
      } else {
      when(strideIndex === 10.U) {
        strideIndex := 0.U
        when(burstIndex === 3.U) { state := done }
          .otherwise { burstIndex := burstIndex + 1.U; state := init }
      }.otherwise { strideIndex := strideIndex + 1.U; state := init }
      }
    }
  }
  io.done := state === done
  io.failed := failed
  io.report := state === report
  io.pressure := false.B // No intentional receiver backpressure in mapping comparison.
  io.writeCycles := writeCycles
  io.readCycles := readCycles
  io.writeLatencySum := 0.U; io.readLatencySum := 0.U; io.readServiceSum := 0.U
  io.awStalls := awStalls; io.wStalls := wStalls; io.bStalls := bStalls
  io.arStalls := arStalls; io.rStalls := rStalls
  io.strideBytes := strideBytes
  io.burstBytes := burstBytes
  io.totalBeats := totalBeats
  io.readTransactions := rTransactions
}
