# Source defines procedures only. Requires a matching, idle U200 design.
proc u200_set {vio key val} {
    set p [get_hw_probes dut/vio_u200_control/DDRU200Top_$key -of_objects $vio]
    if {[llength $p]!=1} {error "Missing $key"}
    set_property OUTPUT_VALUE $val $p
    commit_hw_vio $p
}
proc u200_capture {dir expectedTarget {start 1} {stop 12}} {
    if {$start<1 || $stop>12 || $start>$stop || [current_hw_target] ne $expectedTarget} {error "Check target or range"}
    set d [get_hw_devices xcu200_0]
    set i [get_hw_ilas -of_objects $d]
    set v [get_hw_vios -of_objects $d]
    if {[llength $i]!=1 || [llength $v]!=1} {error "Core mismatch"}
    set done [get_hw_probes *Perf_io_done -of_objects $i]
    if {[llength $done]!=1} {error "Missing done"}
    file mkdir $dir
    set_property CONTROL.TRIGGER_POSITION 512 $i
    set_property TRIGGER_COMPARE_VALUE eq1'b1 $done
    for {set n $start} {$n <= $stop} {incr n} {
        set path $dir/$n.csv
        if {[file exists $path]} {error "Already saved $path"}
        set b [expr {$n<=6 ? 3 : 2}]
        set s [expr {($n-1)%6<3 ? "A" : $b}]
        set m [expr {($n-1)%3}]
        u200_set $v runEnable 0
        u200_set $v burstSelect $b
        u200_set $v strideSelect $s
        u200_set $v modeSelect $m
        after 100
        run_hw_ila $i
        after 100
        u200_set $v runEnable 1
        set err [catch {wait_on_hw_ila -timeout 10 $i} msg]
        u200_set $v runEnable 0
        if {$err} {error $msg}
        write_hw_ila_data -csv_file $path [upload_hw_ila_data $i]
        set f [open $path]
        set rows [split [string trim [read $f]] \n]
        close $f
        set vals {}
        set col 2
        set radix [split [lindex $rows 1] ,]
        foreach x [lrange [split [lindex $rows end] ,] 3 end] {
            if {![regexp {^[a-fA-F0-9]+$} $x]} {error "Invalid sample"}
            switch -- [string trim [lindex $radix [incr col]]] {
                HEX {lappend vals [scan $x %x]}
                UNSIGNED {if {![regexp {^[0-9]+$} $x]} {error "Bad decimal"}; lappend vals [scan $x %d]}
                default {error "Use HEX or UNSIGNED radix"}
            }
        }
        # Probe order from group 2 CSV.
        lassign $vals cal rst run ok fail report wc rc burst stride beats tx lat svc mode
        if {[llength $vals]!=15 || !$cal || $rst || !$run || !$ok || $fail || $mode!=$m || $burst!=(64<<$b) || $stride!=($s eq "A"?65536:$burst) || $beats!=8*$burst || $tx!=($m==2?0:512) || ($rc>0)!=($m!=2) || ($wc>0)!=($m!=1)} {error "Check group $n $vals"}
        u200_set $v runEnable 0
        set f [open $dir/verified.log a]
        puts $f "$n $vals"
        close $f
        puts "PASS $n $vals"
    }
}

