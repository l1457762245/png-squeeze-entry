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
Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
public class KeyTest {
 [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr h,uint m,IntPtr w,IntPtr l);
 public static void Tap(IntPtr h,int vk){
    if(h==IntPtr.Zero)throw new Exception("Missing test form");
    PostMessage(h,256,(IntPtr)vk,(IntPtr)1);
    PostMessage(h,257,(IntPtr)vk,(IntPtr)(-1073741823));
 }
}
'@
function Test-Hold([int]$key){
 $wait=[Diagnostics.Stopwatch]::StartNew()
 do {
  Start-Sleep -Milliseconds 100
  $splash=Get-Process -Name powershell -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowTitle -eq 'StarCat Desktop Animation' } | Select-Object -First 1
 } until ($splash -or $wait.Elapsed.TotalSeconds -gt 12)
 if(!$splash){throw 'Missing splash'}
 $window=$splash.MainWindowHandle
 Start-Sleep -Milliseconds 850
 [KeyTest]::Tap($window,66)
 Start-Sleep -Milliseconds 5300
 if((Test-Path .\visible.txt) -or $splash.HasExited){throw 'No wait, or early key triggered launch'}
 [KeyTest]::Tap($window,$key)
 Write-Host "Held for 6.15 seconds before test key $key"
}
$timer = [Diagnostics.Stopwatch]::StartNew()
$start = Start-Process -FilePath "$root\Start.cmd" -WorkingDirectory $root -PassThru
Test-Hold 32
while(!(Test-Path .\visible.txt) -and $timer.Elapsed.TotalSeconds -lt 22){Start-Sleep -Milliseconds 100}
if(!(Test-Path .\visible.txt)){throw 'Missing dummy window'}
Write-Host 'PASS early key ignored, held beyond timer, Space opened client'
if($timer.Elapsed.TotalSeconds -lt 3.9){throw 'Animation skipped'}
if(!$start.WaitForExit(10000)){throw 'Start.cmd did not finish'}
if($start.ExitCode -ne 0){throw 'Nonzero launcher exit'}
$lnk=Join-Path ([Environment]::GetFolderPath('DesktopDirectory')) 'StarCat Win10.lnk'
if(!(Test-Path -LiteralPath $lnk)){throw 'Missing desktop shortcut'}
$target=(New-Object -ComObject WScript.Shell).CreateShortcut($lnk).TargetPath
if($target -ne "$root\Start.cmd"){throw 'Wrong shortcut destination'}
Write-Host 'PASS splash, delay, client path containing spaces, dummy window and desktop shortcut'
Add-Type -AssemblyName System.Windows.Forms
Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
public class BoundsProbe {
 [StructLayout(LayoutKind.Sequential)] public struct Rect {public int Left,Top,Right,Bottom;}
 [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out Rect r);
 [DllImport("user32.dll")] public static extern bool PrintWindow(IntPtr h,IntPtr dc,uint flags);
}
'@
Wait-Process -Name ChatGPT -Timeout 10 -ErrorAction SilentlyContinue
Remove-Item .\visible.txt
$screen=[Windows.Forms.Screen]::PrimaryScreen.Bounds
$colors=@{}; $sent=$false; $tailColors=@{}
$clock=[Diagnostics.Stopwatch]::StartNew()
$first=-1
$last=-1
Start-Process -FilePath $lnk
while($clock.Elapsed.TotalSeconds -lt 18){
    if(Test-Path .\visible.txt){break}
    $p=Get-Process -Name powershell -ErrorAction SilentlyContinue | Where-Object {$_.MainWindowTitle -eq 'StarCat Desktop Animation'} | Select-Object -First 1
    if($p){
        $hw=$p.MainWindowHandle
        $r=New-Object 'BoundsProbe+Rect'
        if([BoundsProbe]::GetWindowRect($hw,[ref]$r)){
            if($first -lt 0){$first=$clock.ElapsedMilliseconds}
            $last=$clock.ElapsedMilliseconds
            if($r.Left -ne $screen.Left -or $r.Top -ne $screen.Top -or $r.Right -ne $screen.Right -or $r.Bottom -ne $screen.Bottom){throw 'Splash does not cover primary screen'}
            $bmp=New-Object System.Drawing.Bitmap($screen.Width,$screen.Height)
            $graphics=[Drawing.Graphics]::FromImage($bmp)
            $dc=$graphics.GetHdc()
            $ok=[BoundsProbe]::PrintWindow($hw,$dc,0)
            $graphics.ReleaseHdc($dc)
            $graphics.Dispose()
            if($ok){
                $color=$bmp.GetPixel([int]($bmp.Width/2),[int]($bmp.Height/2)).ToArgb().ToString('X8')
                $colors[$color]=1
                if($last-$first -gt 4400){$tailColors[$color]=1}
                if(!$sent -and $last-$first -gt 6100){[KeyTest]::Tap($hw,13);$sent=$true}
            }
            $bmp.Dispose()
        }
    }
    Start-Sleep -Milliseconds 100
}
Write-Host "Measured screen $screen, animation colors $($colors.Keys), observed duration $($last-$first) ms, drive $($root.Substring(0,2))"
if(!(Test-Path .\visible.txt)){throw 'Shortcut failed to reach dummy client'}
if(!$sent -or $tailColors.Count -ne 1 -or !$tailColors.ContainsKey('FF826EF8')){throw 'Missing final frozen test frame'}
Write-Host 'PASS frozen last frame, Enter opened client'
if($colors.Count -lt 2){throw 'Missing animation frames'}
Write-Host 'PASS second launch from desktop shortcut, fullscreen bounds, frame changes, splash timing'
Wait-Process -Name ChatGPT -Timeout 10 -ErrorAction SilentlyContinue
Remove-Item .\visible.txt, .\client.txt
Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes
$ui=Get-Content .\text.txt -Encoding UTF8
$condition=New-Object System.Windows.Automation.PropertyCondition([Windows.Automation.AutomationElement]::NameProperty,$ui[1])
$auto=[Windows.Automation.AutomationElement]::RootElement
$desc=[Windows.Automation.TreeScope]::Descendants
$kids=[Windows.Automation.TreeScope]::Children
$pickerTime=[Diagnostics.Stopwatch]::StartNew()
Start-Process -FilePath "$root\Start.cmd" -ArgumentList 'choose' -WorkingDirectory $root
do {
  Start-Sleep -Milliseconds 200
  $dialog=$auto.FindFirst($kids,$condition)
} until ($null -ne $dialog -or $pickerTime.Elapsed.TotalSeconds -gt 12)
if(!$dialog){throw 'Manual file picker not found'}
Start-Sleep -Milliseconds 650
function ById([string]$id){
  $c=New-Object System.Windows.Automation.PropertyCondition([Windows.Automation.AutomationElement]::AutomationIdProperty,$id)
  return $dialog.FindFirst($desc,$c)
}
Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
public class PickerProbe {
 [DllImport("user32.dll",CharSet=CharSet.Unicode)] static extern IntPtr FindWindowEx(IntPtr p, IntPtr a, string c, string caption);
 [DllImport("user32.dll",CharSet=CharSet.Unicode)] static extern IntPtr SendMessage(IntPtr h, uint message, IntPtr w, string s);
 [DllImport("user32.dll")] static extern bool PostMessage(IntPtr h, uint message, IntPtr w, IntPtr l);
 public static bool Choose(IntPtr dialog,IntPtr wrapper,string filename) {
    IntPtr combo = FindWindowEx(wrapper,IntPtr.Zero,"ComboBox",null);
    IntPtr edit = FindWindowEx(combo==IntPtr.Zero?wrapper:combo,IntPtr.Zero,"Edit",null);
    if(edit==IntPtr.Zero) throw new Exception("Filename Edit not found in test dialog");
    if(SendMessage(edit,12,IntPtr.Zero,filename)==IntPtr.Zero) return false;
    return PostMessage(dialog,273,(IntPtr)1,IntPtr.Zero);
 }
}
'@
$combo=ById '1148'
$parentHandle=[IntPtr]$combo.Current.NativeWindowHandle
$dialogHandle=[IntPtr]$dialog.Current.NativeWindowHandle
if($parentHandle -eq [IntPtr]::Zero -or $dialogHandle -eq [IntPtr]::Zero){throw 'Missing native dialog handles'}
if(![PickerProbe]::Choose($dialogHandle,$parentHandle,$exe)){throw 'Could not set the test dialog filename'}
$pickerTime.Restart()
Test-Hold 65
while(!(Test-Path .\visible.txt) -and $pickerTime.Elapsed.TotalSeconds -lt 16){Start-Sleep -Milliseconds 200}
if(!(Test-Path .\visible.txt)){throw 'Manual selection failed'}
if((Get-Content .\client.txt -Encoding UTF8 -TotalCount 1) -ne $exe){throw 'Selected path was not saved'}
Write-Host 'PASS manual Windows file picker, letter A and saved client path'
