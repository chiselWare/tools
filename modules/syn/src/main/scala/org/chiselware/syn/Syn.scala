// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.syn

import java.io.{ File, PrintWriter }

/** Synthesis utilities
  *
  * These set of utilities automatically generate the synthesis regression
  * harness for all the specified configurations of the core.
  *
  * The three utilities are:
  * ```
  * {{{
  * 1. YosysTclFile generates a synthesis script for each configuration
  * 2. StaTclFile generates a STA script for each configuration
  * 3. RunScriptFile generates a bash script for running synthesis and STA
  *
  * Structure of generated files is as follows:
  *    generated/synTestCases/ -- by Main
  *      run.sh -- by RunScriptFile
  *      area_summary.rpt -- by run.sh
  *      timing_summary.rpt -- by run.sh
  *      <configName>/ -- by Main
  *        filelist.f -- by Main
  *        <class>.sv -- by Main
  *        <class>_net.v -- by run.sh
  *        <class>.sdc -- by Main
  *        <class>.yo.tcl -- by YosysTclFile
  *        <class>.sta.tcl -- by StaTclFile
  *        yosys.log -- by run.sh
  *        timing.rpt -- by run.sh
  *  }}}
  * ```
  */

/** Create TCL file for Yosys synthesis
  */
object YosysTclFile {

  /** Writes a TCL for for the core into the synthesis test case directory
    * associated with the generated Verilog.
    *
    * @param mainClassName
    *   The main class name of the core (e.g. Dff)
    * @param synTestDir
    *   The directory in which to write the TCL file. The file name is in the
    *   format of <mainClassName>_yo.tcl
    * @group yosys
    */
  def create(
      mainClassName: String,
      synTestDir: String,
    ): Unit = {
    val techLib = "../../../src/main/resources/stdcells.lib"
    val yosysFileData =
      s"""
      |yosys -import
      |
      |# Read in all the Verilog files in the filelist
      |set f [open filelist.f]
      |while {[gets $$f line] > -1} {
      |  read_verilog -sv $$line
      |}
      |close $$f
      |
      |# Synthesize, optimize, write out netlist and report
      |hierarchy -check -top $mainClassName
      |synth -top $mainClassName
      |flatten
      |dfflibmap -liberty $techLib
      |abc -liberty $techLib
      |opt_clean -purge
      |write_verilog -noattr ${mainClassName}_net.v
      |stat -liberty $techLib
    """.stripMargin.trim

    println(s"Writing Yosys TCL file to $synTestDir")
    val yosysFileDir = new File(synTestDir)
    yosysFileDir.mkdirs()
    val yosysFileName = new File(s"$yosysFileDir/$mainClassName.yo.tcl")
    val yosysFile = new PrintWriter(yosysFileName)
    yosysFile.write(s"${yosysFileData}")
    yosysFile.close()
  }

}

/** Create TCL file for STA static timing analysis
  */
object StaTclFile {

  /** Writes a TCL script for the core into the synthesis test case directory
    * associated with the generated Verilog.
    *
    * @param mainClassName
    *   The main class name of the core (e.g. Dff)
    * @param synTestDir
    *   The directory in which to write the TCL. The file name is in the format
    *   of <mainClassName>_sta.tcl
    */
  def create(
      mainClassName: String,
      synTestDir: String,
    ): Unit = {
    val techLib = "../../../src/main/resources/stdcells.lib"
    val staFileData =
      s"""
      |read_liberty $techLib
      |read_verilog ${mainClassName}_net.v
      |link_design $mainClassName
      |source $mainClassName.sdc
      |check_setup
      |report_checks
    """.stripMargin.trim

    println(s"Writing STA TCL file to $synTestDir")
    val staFileDir = new File(synTestDir)
    staFileDir.mkdirs()
    val staFileName = new File(s"$staFileDir/$mainClassName.sta.tcl")
    val staFile = new PrintWriter(staFileName)
    staFile.write(s"${staFileData}")
    staFile.close()
  }

}

/** Create bash script to run synthesis and static timing analysis scripts
  */
object RunScriptFile {

  /** Writes a bash script that runs synthesis and static timing analysis for
    * all the test cases and organizes the results when ran.
    *
    * @param mainClassName
    *   The main class name of the core (e.g. Dff)
    * @param configs
    *   A space-separated list of configuratons to run
    * @param runDir
    *   The directory in which to write the script
    */
  def create(
      mainClassName: String,
      configs: String,
      runDir: String,
    ): Unit = {
    val nand2Area = 0.798 // Nangate 45nm

    val runScriptFileData =
      s"""
      |#!/bin/bash
      |
      |declare -a tool=(yosys sta) 
      |for toolCase in "$${tool[@]}"; do
      |  if command -v $$toolCase &>/dev/null; then
      |    echo "$$toolCase found"
      |  else
      |  echo "$$toolCase not found" >> ../error.rpt
      |  echo "$$toolCase not found. Aborting synthesis"
      |  return 1
      | fi
      |done
      |
      |# Synthesize each of the test cases
      |declare -a arr=(${configs})
      |for testCase in "$${arr[@]}"; do
      |  cd $$testCase
      |  echo "*** Synthesizing test case:  " $$testCase
      |  echo "" 
      |  yosys -Qv 1 -l yosys.log $mainClassName.yo.tcl  
      |  echo "" 
      |  
      |  echo "$mainClassName gate count report" 
      |  echo "---------------------------------------------------"
      |  file=yosys.log
      |  areaLine=$$(grep "Chip area" $$file)
      |  floatArea=$$(printf "%s\n" "$$areaLine" | cut -d':' -f 2)
      |  intArea=$$(echo $${floatArea%.*})
      |  gates=$$(echo "$$intArea/$nand2Area" | bc)
      |  echo -e "$$testCase = \t $$gates gates" >> ../area_summary.rpt
      |  echo -e "$$testCase = \t $$gates gates" 
      |  echo ""
      |
      |  echo "*** Running STA on " $$testCase
      |  sta -no_init -no_splash -exit $mainClassName.sta.tcl | tee ./timing.rpt
      |  timing=`grep slack ./timing.rpt`
      |  echo -e "$$testCase = \t $$timing" >> ../timing_summary.rpt 
      |  echo -e "$$testCase = \t $$timing"
      |  cd ..
      |done
    """.stripMargin.trim

    println(
      s"Writing script to run synthesis and static timing analysis on this configuration of $mainClassName to ${runDir}/run.sh",
    )
    val runScriptFileName = new File(s"${runDir}/run.sh")
    val runScriptFile = new PrintWriter(runScriptFileName)
    runScriptFile.write(s"${runScriptFileData}")
    runScriptFile.close()
  }

}
