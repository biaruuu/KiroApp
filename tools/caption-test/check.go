// Command check feeds each sample through the app's native caption converter and compares the
// result with the file in expected/. Test tool only: nothing here ships inside the app.
package main

import (
	"bytes"
	"flag"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
)

// The formats the native converter handles. ASS and TTML must come out unchanged apart from line endings.
var samples = []string{"dialogue.srt", "missing-blank-lines.vtt", "plain.sbv", "lyrics.lrc", "signs.ass", "story.ttml"}

func main() {
	converter := flag.String("converter", "", "path to the compiled normalize_main")
	update := flag.Bool("update", false, "rewrite expected/ from the current output")
	flag.Parse()

	failed := 0
	for _, name := range samples {
		input, err := os.ReadFile(filepath.Join("samples", name))
		if err != nil {
			fmt.Println("FAIL", name, err)
			failed++
			continue
		}
		cmd := exec.Command(*converter)
		cmd.Stdin = bytes.NewReader(input)
		got, err := cmd.Output()
		if err != nil || len(got) == 0 {
			fmt.Println("FAIL", name, "converter gave nothing:", err)
			failed++
			continue
		}
		golden := filepath.Join("expected", name+".out")
		if *update {
			if err := os.WriteFile(golden, got, 0o644); err != nil {
				fmt.Println("FAIL", name, err)
				failed++
			}
			continue
		}
		want, err := os.ReadFile(golden)
		if err != nil || !bytes.Equal(got, want) {
			fmt.Printf("FAIL %s\n--- wanted\n%s\n--- got\n%s\n", name, want, got)
			failed++
			continue
		}
		fmt.Println("ok  ", name)
	}
	if failed > 0 {
		os.Exit(1)
	}
}
