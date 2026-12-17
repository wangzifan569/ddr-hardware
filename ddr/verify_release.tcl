set project_dir ./project
if {[file exists $project_dir]} {
    set project_dir [file join project "verify_[clock clicks]_[pid]"]
}
puts "Verification project: [file normalize $project_dir]"
create_project test $project_dir -part xcu200-fsgd2104-2-e
source Verilog/DDRU200Top_ips.tcl
add_files {generated/rtl/DDRU200Top.sv ddr/U200BoardTop.sv}
add_files -fileset constrs_1 [glob ddr/constraints/*.xdc]
set_property USED_IN_SYNTHESIS false [get_files u200_clock_route.xdc]
set_property top U200BoardTop [current_fileset]
update_compile_order -fileset sources_1
check_syntax
puts CHECK_COMPLETE
