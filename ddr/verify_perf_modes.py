"""Run on the remote Linux host, from the ddr-hardware repository.

Independent, synthetic AXI slave test. This does not model DDR timing.
"""
from pathlib import Path
import shutil
import tempfile
import re
import subprocess
import sys
from datetime import datetime

BODY = r'''
  initial clock = 0;
  always #5 clock = ~clock;
  DDRU200Perf dut(.*);

  // Compressed test memory: every DUT beat must contain eight equal lanes.
  // Tags prevent a previous test case from supplying unwritten data.
  logic [63:0] memory [0:1048575];
  bit [31:0] tags [0:1048575];
  integer case_id = 0;
  integer cycle = 0;
  integer passes = 0;
  bit write_active = 0, read_active = 0;
  logic [33:0] write_addr, read_addr;
  integer write_len, read_len, write_beat, read_beat, read_delay;
  longint unsigned issue_cycle;
  longint unsigned expected_latency, expected_service;
  bit phase_seen = 0, b_measured = 0;
  longint unsigned phase_first, last_write_response, last_read_beat;
  integer measured_ar, measured_r, measured_w;
  logic [63:0] lane_expected;
  logic [33:0] current_write, current_read;

  function automatic integer mem_index(input logic [33:0] addr);
    // The supported sweep spans less than 32 MiB in each 256 MiB window.
    mem_index = {addr[28], addr[24:6]};
  endfunction
  assign current_write = write_addr + write_beat * 64;
  assign current_read = read_addr + read_beat * 64;
  assign io_axi_aw_ready = !reset && !write_active && !io_axi_b_valid && cycle % 7 != 0;
  assign io_axi_w_ready = !reset && write_active && cycle % 5 != 0;
  assign io_axi_ar_ready = !reset && !read_active && cycle % 3 != 0;
  assign io_axi_r_valid = !reset && read_active && read_delay == 0;
  assign io_axi_r_bits_data = {8{memory[mem_index(current_read)]}};
  assign io_axi_r_bits_last = read_beat == read_len;
  assign io_axi_r_bits_id = 0;
  assign io_axi_r_bits_resp = 0;
  assign io_axi_b_bits_id = 0;
  assign io_axi_b_bits_resp = 0;

  always @(posedge clock) begin
    if (reset) begin
      cycle <= 0;
      write_active <= 0;
      read_active <= 0;
      write_addr <= 0; read_addr <= 0;
      write_len <= 0; read_len <= 0;
      write_beat <= 0; read_beat <= 0; read_delay <= 0;
      io_axi_b_valid <= 0;
      issue_cycle <= 0;
      expected_latency <= 0; expected_service <= 0;
      measured_ar <= 0; measured_r <= 0; measured_w <= 0;
      phase_seen <= 0; b_measured <= 0;
      phase_first <= 0; last_write_response <= 0; last_read_beat <= 0;
    end else begin
      cycle <= cycle + 1;
      if (!phase_seen &&
          ((io_axi_aw_valid && io_axi_aw_bits_addr[28]) ||
           (io_axi_ar_valid && !io_axi_ar_bits_addr[28]))) begin
        phase_seen <= 1;
        phase_first <= cycle;
      end
      if (io_axi_b_valid && io_axi_b_ready) begin
        io_axi_b_valid <= 0;
        if (b_measured) last_write_response <= cycle;
      end
      if (io_axi_aw_valid && io_axi_aw_ready) begin
        if (io_axi_aw_bits_size != 6 || io_axi_aw_bits_burst != 1 || io_axi_aw_bits_id != 0)
          $fatal(1, "Unsupported AW attributes");
        if ({1'b0, io_axi_aw_bits_addr[11:0]} + (io_axi_aw_bits_len + 1) * 64 > 4096)
          $fatal(1, "AW crossed 4 KiB");
        if (io_modeSelect == 1 && io_axi_aw_bits_addr[28])
          $fatal(1, "Read-only mode issued a measured write");
        write_active <= 1;
        write_addr <= io_axi_aw_bits_addr;
        write_len <= io_axi_aw_bits_len;
        write_beat <= 0;
      end
      if (io_axi_w_valid && io_axi_w_ready) begin
        if (io_axi_w_bits_last !== (write_beat == write_len))
          $fatal(1, "Incorrect WLAST");
        if (io_axi_w_bits_strb !== 64'hffffffffffffffff)
          $fatal(1, "Incorrect write strobe");
        lane_expected = (current_write >> 6) + 64'h1234;
        if (io_axi_w_bits_data !== {8{lane_expected}})
          $fatal(1, "Incorrect write data");
        memory[mem_index(current_write)] = io_axi_w_bits_data[63:0];
        tags[mem_index(current_write)] = case_id;
        if (write_addr[28]) measured_w <= measured_w + 1;
        if (write_beat == write_len) begin
          write_active <= 0;
          io_axi_b_valid <= 1;
          b_measured <= write_addr[28];
        end else write_beat <= write_beat + 1;
      end
      if (read_active && read_delay > 0) read_delay <= read_delay - 1;
      if (io_axi_ar_valid && io_axi_ar_ready) begin
        if (io_axi_ar_bits_size != 6 || io_axi_ar_bits_burst != 1 || io_axi_ar_bits_id != 0)
          $fatal(1, "Unsupported AR attributes");
        if ({1'b0, io_axi_ar_bits_addr[11:0]} + (io_axi_ar_bits_len + 1) * 64 > 4096)
          $fatal(1, "AR crossed 4 KiB");
        if (io_modeSelect == 2 && !io_axi_ar_bits_addr[28])
          $fatal(1, "Write-only mode issued a measured read");
        read_active <= 1;
        read_addr <= io_axi_ar_bits_addr;
        read_len <= io_axi_ar_bits_len;
        read_beat <= 0;
        read_delay <= 5;
        issue_cycle <= cycle;
        if (!io_axi_ar_bits_addr[28]) measured_ar <= measured_ar + 1;
      end
      if (io_axi_r_valid && io_axi_r_ready) begin
        if (tags[mem_index(current_read)] != case_id)
          $fatal(1, "Read before write at %h", current_read);
        if (!read_addr[28]) begin
          measured_r <= measured_r + 1;
          last_read_beat <= cycle;
          if (read_beat == 0)
            expected_latency <= expected_latency + (cycle - issue_cycle);
          if (read_beat == read_len)
            expected_service <= expected_service + (cycle - issue_cycle);
        end
        if (read_beat == read_len) read_active <= 0;
        else begin
          read_beat <= read_beat + 1;
          read_delay <= (read_beat % 3 == 0) ? 2 : 0;
        end
      end
    end
  end

  task automatic run_case(input integer mode_value, burst_value, stride_value);
    integer waited;
    longint unsigned expected_cycles;
    begin
      @(negedge clock);
      reset = 1;
      case_id = case_id + 1;
      io_modeSelect = mode_value;
      io_burstSelect = burst_value;
      io_strideSelect = stride_value;
      repeat (5) @(negedge clock);
      reset = 0;
      waited = 0;
      while (io_done !== 1'b1 && waited < 200000) begin
        @(negedge clock);
        waited = waited + 1;
      end
      if (io_done !== 1'b1) $fatal(1, "TIMEOUT case %0d", case_id);
      if (io_failed !== 1'b0) $fatal(1, "DUT failed case %0d", case_id);
      if (io_testMode !== mode_value[1:0]) $fatal(1, "Wrong latched mode");
      if (io_burstBytes != (64 << burst_value) || io_strideBytes != (64 << stride_value))
        $fatal(1, "Wrong latched parameters");
      if (io_totalBeats != (512 << burst_value)) $fatal(1, "Wrong total beats");
      if (measured_w != ((mode_value == 1) ? 0 : io_totalBeats))
        $fatal(1, "Wrong measured write count");
      if (measured_r != ((mode_value == 2) ? 0 : io_totalBeats))
        $fatal(1, "Wrong measured read count");
      if (io_readTransactions != measured_ar) $fatal(1, "Wrong measured AR count");
      if (io_readLatencySum !== expected_latency || io_readServiceSum !== expected_service)
        $fatal(1, "Latency mismatch: DUT %0d/%0d expected %0d/%0d",
          io_readLatencySum, io_readServiceSum, expected_latency, expected_service);
      if (!phase_seen) $fatal(1, "No measured phase observed");
      if (mode_value == 1) expected_cycles = last_read_beat - phase_first + 1;
      else if (mode_value == 2) expected_cycles = last_write_response - phase_first + 1;
      else expected_cycles = ((last_read_beat > last_write_response) ?
        last_read_beat : last_write_response) - phase_first + 1;
      if (mode_value != 1 && io_writeCycles !== expected_cycles)
        $fatal(1, "Write interval mismatch: DUT %0d expected %0d", io_writeCycles, expected_cycles);
      if (mode_value != 2 && io_readCycles !== expected_cycles)
        $fatal(1, "Read interval mismatch: DUT %0d expected %0d", io_readCycles, expected_cycles);
      if (mode_value == 1) begin
        if (io_writeCycles != 0 || io_readCycles == 0) $fatal(1, "Read-only cycle count");
      end else if (mode_value == 2) begin
        if (io_readCycles != 0 || io_writeCycles == 0) $fatal(1, "Write-only cycle count");
      end else if (io_writeCycles == 0 || io_writeCycles != io_readCycles)
        $fatal(1, "Mixed cycle count");
      // Completion must hold until reset, with no more AXI requests.
      repeat (4) @(negedge clock);
      if (!io_done || io_axi_aw_valid || io_axi_ar_valid || io_axi_w_valid)
        $fatal(1, "Activity after completion");
      passes = passes + 1;
      $display("CASE_PASS mode=%0d B=%0d S=%0d AR=%0d latency=%0d service=%0d",
        mode_value, io_burstBytes, io_strideBytes, measured_ar,
        io_readLatencySum, io_readServiceSum);
    end
  endtask

  initial begin
    reset = 1;
    io_modeSelect = 0; io_burstSelect = 0; io_strideSelect = 0;
    for (integer m = 0; m < 3; m = m + 1) begin
      run_case(m, 2, 2);
      run_case(m, 2, 10);
      run_case(m, 3, 3);
      run_case(m, 3, 10);
      // Overlapping logical requests exercise physical burst splitting.
      run_case(m, 3, 0);
    end
    if (passes != 15) $fatal(1, "Missing cases");
    $display("U200_MODES_SIM_PASS cases=%0d", passes);
    $finish;
  end
endmodule
'''


def prepare(repo, work):
    source = repo / 'Verilog/DDRU200Top.sv'
    modules = re.findall(r'(?m)^module DDRU200Perf\b.*?^endmodule\b', source.read_text(), re.S)
    if len(modules) != 1:
        raise RuntimeError('Cannot find exactly one DDRU200Perf module')
    rtl = modules[0]
    header = rtl.split(');', 1)[0]
    ports = re.findall(r'\b(input|output)\s*(\[[^\]]+\])?\s*(\w+)\s*[,\n]', header + '\n')
    names = {name for _, _, name in ports}
    required = {'io_modeSelect', 'io_testMode', 'io_readLatencySum', 'io_readServiceSum'}
    if not required <= names:
        raise RuntimeError('RTL is missing the latest mode/latency ports')
    declarations = '\n'.join(f'  logic {width} {name};' for _, width, name in ports)
    work.mkdir(parents=True, exist_ok=False)
    (work / 'DDRU200Perf.sv').write_text('`timescale 1ns/1ps\n' + rtl + '\n')
    (work / 'tb_u200_modes.sv').write_text('`timescale 1ns/1ps\nmodule tb_u200_modes;\n' + declarations + '\n' + BODY)


def main():
    repo = Path.cwd()
    if not (repo / 'ddr/src/DDRU200Perf.scala').is_file():
        raise RuntimeError('Run this script from the ddr-hardware directory')
    missing = [name for name in ('xvlog', 'xelab', 'xsim') if not shutil.which(name)]
    if missing:
        raise RuntimeError('Source Vivado settings64.sh first. Missing on PATH: ' + ', '.join(missing))
    work = Path(tempfile.gettempdir()) / ('u200_modes_sim_' + datetime.now().strftime('%Y%m%d_%H%M%S_%f'))
    prepare(repo, work)
    print('Simulation directory:', work, flush=True)
    stages = [
        ('compile', ['xvlog', '-sv', 'DDRU200Perf.sv', 'tb_u200_modes.sv']),
        ('elaborate', ['xelab', 'work.tb_u200_modes', '-s', 'u200_modes_sim']),
        ('simulate', ['xsim', 'u200_modes_sim', '-R']),
    ]
    for name, cmd in stages:
        log = work / (name + '.log')
        print('Running:', name, flush=True)
        with log.open('w') as output:
            result = subprocess.run(cmd, cwd=work, stdout=output, stderr=subprocess.STDOUT)
        text = log.read_text(errors='replace')
        if result.returncode or re.search(r'(?im)^\s*(?:FATAL_ERROR:|Fatal:|ERROR:)', text):
            print('\n'.join(text.splitlines()[-35:]))
            raise RuntimeError(f'{name} failed; full log: {log}')
        if name == 'simulate':
            for line in text.splitlines():
                if 'CASE_PASS' in line or 'U200_MODES_SIM_PASS' in line:
                    print(line)
            if 'U200_MODES_SIM_PASS cases=15' not in text:
                raise RuntimeError(f'Simulation did not finish all tests; see {log}')
    print('PASS: all 15 synthetic AXI tests completed.')
    print('This verifies functional bookkeeping, not physical DDR performance.')


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        print('FAIL:', error, file=sys.stderr)
        sys.exit(1)
