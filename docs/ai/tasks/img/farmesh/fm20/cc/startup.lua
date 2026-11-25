-- full bench: refresh a monitor as fast as it goes (CC monitor crash repro)
local m = peripheral.find("monitor")
local n = 0
while true do
  n = n + 1
  if m then
    m.setTextScale(0.5); m.clear(); m.setCursorPos(1, 1); m.write("tick " .. n)
    m.setCursorPos(1, 2); m.write(os.clock())
  end
  sleep(0.05)
end
