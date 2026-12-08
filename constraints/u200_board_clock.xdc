set_property PACKAGE_PIN AY37 [get_ports c0_sys_clk_p]
set_property PACKAGE_PIN AY38 [get_ports c0_sys_clk_n]
set_property IOSTANDARD LVDS [get_ports {c0_sys_clk_p c0_sys_clk_n}]
create_clock -name board_sys_clk -period 3.333333 [get_ports c0_sys_clk_p]
