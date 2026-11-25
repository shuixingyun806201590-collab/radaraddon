-- full bench: refresh a monitor as fast as it goes (CC monitor crash repro); logs each boot and every 20th draw to /bench.log
local m = peripheral.find("monitor")
local function log(s)
  local f = fs.open("bench.log", "a"); if f then f.writeLine(os.epoch("utc") .. " " .. s); f.close() end
end
log("boot monitor=" .. tostring(m ~= nil))
local n = 0
while true do
  n = n + 1
  if m then
    m.setTextScale(0.5); m.clear(); m.setCursorPos(1, 1); m.write("tick " .. n)
    m.setCursorPos(1, 2); m.write(os.clock())
  end
  if n % 20 == 0 then log("draw " .. n) end
  sleep(0.05)
end
