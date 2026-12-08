module U200BoardTop(
  input wire  c0_sys_clk_p,
  input wire  c0_sys_clk_n,
  output wire  c0_ddr4_act_n,
  output wire [16:0] c0_ddr4_adr,
  output wire [1:0] c0_ddr4_ba,
  output wire [1:0] c0_ddr4_bg,
  output wire  c0_ddr4_cke,
  output wire  c0_ddr4_odt,
  output wire  c0_ddr4_cs_n,
  output wire  c0_ddr4_ck_t,
  output wire  c0_ddr4_ck_c,
  output wire  c0_ddr4_reset_n,
  output wire  c0_ddr4_parity,
  inout wire [71:0] c0_ddr4_dq,
  inout wire [17:0] c0_ddr4_dqs_t,
  inout wire [17:0] c0_ddr4_dqs_c
);

  DDRU200Top dut (
    .ddr_pin_ddr0_sys_100M_p(c0_sys_clk_p),
    .ddr_pin_ddr0_sys_100M_n(c0_sys_clk_n),
    .ddr_pin_act_n(c0_ddr4_act_n),
    .ddr_pin_adr(c0_ddr4_adr),
    .ddr_pin_ba(c0_ddr4_ba),
    .ddr_pin_bg(c0_ddr4_bg),
    .ddr_pin_cke(c0_ddr4_cke),
    .ddr_pin_odt(c0_ddr4_odt),
    .ddr_pin_cs_n(c0_ddr4_cs_n),
    .ddr_pin_ck_t(c0_ddr4_ck_t),
    .ddr_pin_ck_c(c0_ddr4_ck_c),
    .ddr_pin_reset_n(c0_ddr4_reset_n),
    .ddr_pin_parity(c0_ddr4_parity),
    .ddr_pin_dq(c0_ddr4_dq),
    .ddr_pin_dqs_t(c0_ddr4_dqs_t),
    .ddr_pin_dqs_c(c0_ddr4_dqs_c)
  );
endmodule
