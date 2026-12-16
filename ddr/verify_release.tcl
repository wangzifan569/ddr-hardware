create_project test ./project -part xcu200-fsgd2104-2-e
set_property BOARD_PART xilinx.com:au200:part0:1.3 [current_project]
source ddr/create_ila.tcl
source ddr/create_vio.tcl
source ddr/create_ddr4.tcl
foreach name {DDR4_mig_blackbox ila_u200_status_inner vio_u200_control_inner} {
    set obj [get_ips $name]
    if {[llength $obj]!=1 || [get_property IS_LOCKED $obj]} {error $name}
}
add_files {generated/rtl/DDRU200Top.sv ddr/U200BoardTop.sv}
add_files -fileset constrs_1 [glob ddr/constraints/*.xdc]
set_property USED_IN_SYNTHESIS false [get_files u200_clock_route.xdc]
set_property top U200BoardTop [current_fileset]
generate_target all [get_ips]
update_compile_order -fileset sources_1
check_syntax
puts CHECK_COMPLETE
