$ErrorActionPreference = 'Stop'
$Error.Clear()
$root = Join-Path $env:RUNNER_TEMP 'StarCat QA'
New-Item -ItemType Directory -Path $root -Force | Out-Null
Copy-Item "$PSScriptRoot\Start.cmd","$PSScriptRoot\text.txt" $root
Set-Location $root
$cmd = Get-Content .\Start.cmd | Where-Object { $_ -like 'powershell.exe*' }
$code = $cmd.Split('"')[1]
$tokens = $null
$issues = $null
$null = [System.Management.Automation.Language.Parser]::ParseInput($code,[ref]$tokens,[ref]$issues)
if($issues.Count) { throw ($issues | Out-String) }
Write-Host 'PASS Windows PowerShell parser'
Add-Type -AssemblyName System.Drawing
$iconStream = [IO.File]::Create("$root\GPT.ico")
[Drawing.SystemIcons]::Application.Save($iconStream)
$iconStream.Close()
[IO.File]::WriteAllBytes("$root\StarCat.gif",[Convert]::FromBase64String('R0lGODlhYAA2AIEAABcjSAAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQAFAAAACwAAAAAYAA2AAAIdQABCBxIsKDBgwgTKlzIsKHDhxAjSpxIsaLFixgzatzIsaPHjyBDihxJsqTJkyhTqlzJsqXLlzBjypxJs6bNmzhz6tzJs6fPn0CDCh1KtKjRo0iTKl3KtKnTp1CjSp1KtarVq1izat3KtavXr2DDih1LtmzIgAAh+QQBFAABACwAAAAAYAA2AIFF2+0AAAAAAAAAAAAIdQABCBxIsKDBgwgTKlzIsKHDhxAjSpxIsaLFixgzatzIsaPHjyBDihxJsqTJkyhTqlzJsqXLlzBjypxJs6bNmzhz6tzJs6fPn0CDCh1KtKjRo0iTKl3KtKnTp1CjSp1KtarVq1izat3KtavXr2DDih1LtmzIgAAh+QQBFAABACwAAAAAYAA2AIGCbvgAAAAAAAAAAAAIdQABCBxIsKDBgwgTKlzIsKHDhxAjSpxIsaLFixgzatzIsaPHjyBDihxJsqTJkyhTqlzJsqXLlzBjypxJs6bNmzhz6tzJs6fPn0CDCh1KtKjRo0iTKl3KtKnTp1CjSp1KtarVq1izat3KtavXr2DDih1LtmzIgAA7'))
$exe=Join-Path $root 'ChatGPT.exe'
Add-Type -OutputType WindowsApplication -OutputAssembly $exe -ReferencedAssemblies System.Windows.Forms.dll,System.Drawing.dll -TypeDefinition @'
using System;
using System.Windows.Forms;
using System.IO;
public class WindowProbe {
  [STAThread] public static void Main(){
    Form form = new Form();
    form.Text = "StarCat QA - dummy window";
    Timer t = new Timer();
    t.Interval = 4000;
    t.Tick += delegate {form.Close();};
    form.Shown += delegate {
      File.WriteAllText(Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "visible.txt"), DateTime.UtcNow.Ticks.ToString());
      t.Start();
    };
    Application.Run(form);
  }
}
'@
$exe | Set-Content -LiteralPath .\client.txt -Encoding UTF8
$timer = [Diagnostics.Stopwatch]::StartNew()
$start = Start-Process -FilePath "$root\Start.cmd" -WorkingDirectory $root -PassThru
$seen=$false
while($timer.Elapsed.TotalSeconds -lt 22){
  $found = Get-Process -Name powershell -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowTitle -eq 'StarCat Desktop Animation' }
  if($found){$seen=$true}
  if(Test-Path .\visible.txt){break}
  Start-Sleep -Milliseconds 100
}
if(!(Test-Path .\visible.txt)){throw 'Missing dummy window'}
if(!$seen){throw 'Missing splash window'}
if($timer.Elapsed.TotalSeconds -lt 3.9){throw 'Animation skipped'}
if(!$start.WaitForExit(10000)){throw 'Start.cmd did not finish'}
if($start.ExitCode -ne 0){throw 'Nonzero launcher exit'}
$lnk=Join-Path ([Environment]::GetFolderPath('DesktopDirectory')) 'StarCat Win10.lnk'
if(!(Test-Path -LiteralPath $lnk)){throw 'Missing desktop shortcut'}
$target=(New-Object -ComObject WScript.Shell).CreateShortcut($lnk).TargetPath
if($target -ne "$root\Start.cmd"){throw 'Wrong shortcut destination'}
Write-Host 'PASS splash, delay, client path containing spaces, dummy window and desktop shortcut'
