@echo off
REM Run as Administrator on the laptop(s) that host the Gateway and the Score Service.
REM Opens TCP 5000 (Gateway socket), 1099 (RMI registry) and 1100 (RMI scoreboard object).
netsh advfirewall firewall add rule name="TaskBattle Gateway 5000" dir=in action=allow protocol=TCP localport=5000
netsh advfirewall firewall add rule name="TaskBattle RMI 1099" dir=in action=allow protocol=TCP localport=1099
netsh advfirewall firewall add rule name="TaskBattle RMI 1100" dir=in action=allow protocol=TCP localport=1100
pause
