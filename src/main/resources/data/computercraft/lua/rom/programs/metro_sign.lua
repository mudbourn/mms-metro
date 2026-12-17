-- mms-metro platform signage for CC:Tweaked monitors, run as metro_sign [send <channel> | show <channel>]
-- Run it from startup.lua: the sign reboots its computer every 20 minutes and after a failed setup

-- Sign settings, used as-is when no station block or sender is available
local CONFIG = {
  station = "Central",
  line = "Line 1",
  lineColor = "red",
  direction = "NORTHBOUND",
  transferLine = "",
  exitSide = "Left",
  terminus = false,
  textScale = 1,
  etaPadding = 1.1,
  etaStepSeconds = 15,
  refreshSeconds = 1,
  frameSeconds = 0.25,
  scrollGap = 4,
  scrollPauseFrames = 8,
  signalTimeoutSeconds = 10,
  settleSeconds = 5,
  retrySeconds = 10,
  rebootSeconds = 1200,
  alertAfterSeconds = 60,
  lostAfterSeconds = 30,
}

-- Files that carry alert state across reboots
local ALERTED_FILE = "/.metro_sign_alerted"
local RECEIVERS_FILE = "/.metro_sign_receivers"

-- Rednet protocol shared by senders and receivers
local PROTOCOL = "mms_metro_sign"

-- Line colour names mapped to CC colours
local COLOR_NAMES = {
  white = colors.white,
  orange = colors.orange,
  magenta = colors.magenta,
  light_blue = colors.lightBlue,
  yellow = colors.yellow,
  lime = colors.lime,
  pink = colors.pink,
  gray = colors.gray,
  light_gray = colors.lightGray,
  cyan = colors.cyan,
  purple = colors.purple,
  blue = colors.blue,
  brown = colors.brown,
  green = colors.green,
  red = colors.red,
  black = colors.black,
}

-- Resolve a colour name, falling back to white
local function lineColour(name)
  return COLOR_NAMES[string.lower(name or "")] or colors.white
end

-- Pick black or white text for readability on a background
local function textOn(bg)
  if bg == colors.white or bg == colors.yellow or bg == colors.lime
    or bg == colors.lightBlue or bg == colors.lightGray or bg == colors.pink then
    return colors.black
  end
  return colors.white
end

-- Frames drawn so far, drives the scrolling of text too wide for its row
local scrollFrame = 0

-- True during the lit half of each blink second
local function blinkOn()
  return math.floor(os.clock()) % 2 == 0
end

-- The visible slice of text for this frame, scrolling it when wider than width
local function scrolled(text, width)
  if #text <= width then
    return text
  end
  local loop = text .. string.rep(" ", CONFIG.scrollGap)
  local cycle = #loop + CONFIG.scrollPauseFrames
  local offset = math.max(0, scrollFrame % cycle - CONFIG.scrollPauseFrames)
  return (loop .. loop):sub(offset + 1, offset + width)
end

-- Write text centred on a row, scrolling it when too wide
local function centre(mon, y, text, fg, bg)
  local w = mon.getSize()
  mon.setCursorPos(1, y)
  mon.setBackgroundColor(bg)
  mon.write(string.rep(" ", w))
  text = scrolled(text, w)
  local x = math.max(1, math.floor((w - #text) / 2) + 1)
  mon.setCursorPos(x, y)
  mon.setTextColor(fg)
  mon.write(text:sub(1, w))
end

-- Write a label and value on one row
local function row(mon, y, label, value, accent)
  local w = mon.getSize()
  mon.setBackgroundColor(colors.black)
  mon.setCursorPos(1, y)
  mon.write(string.rep(" ", w))
  mon.setCursorPos(2, y)
  mon.setTextColor(colors.lightGray)
  mon.write(label:sub(1, w - 1))
  mon.setTextColor(accent or colors.white)
  mon.write(" " .. scrolled(value, math.max(0, w - #label - 2)))
end

-- Write a label on the left and a status flush right on one row
local function split(mon, y, label, status, accent)
  local w = mon.getSize()
  mon.setBackgroundColor(colors.black)
  mon.setCursorPos(1, y)
  mon.write(string.rep(" ", w))
  mon.setCursorPos(2, y)
  mon.setTextColor(colors.white)
  mon.write(label:sub(1, math.max(0, w - #status - 3)))
  mon.setCursorPos(math.max(1, w - #status), y)
  mon.setTextColor(accent)
  mon.write(status)
end

-- Draw the clock band along the bottom, padded a row above and below when tall enough, and return its top row
local function footer(mon, h, rows)
  local top = h - rows + 1
  for y = top, h do
    centre(mon, y, "", colors.white, colors.gray)
  end
  centre(mon, top + math.floor((rows - 1) / 2), textutils.formatTime(os.time(), true), colors.white, colors.gray)
  return top
end

-- Format seconds as m:ss
local function clock(seconds)
  return string.format("%d:%02d", math.floor(seconds / 60), seconds % 60)
end

-- Upper-bound ETA in seconds, padded for holds behind other trains, rounded up to the step
local function upperSeconds(seconds)
  local step = CONFIG.etaStepSeconds
  return math.max(step, math.ceil(seconds * CONFIG.etaPadding / step) * step)
end

local function readStation(station)
  if not station then
    return nil, nil
  end
  local ok, info = pcall(station.getStation)
  if not ok or type(info) ~= "table" then
    return nil, nil
  end
  local okArr, arrivals = pcall(station.getArrivals)
  local nextTrain = okArr and arrivals[1]
  return {
    station = info.name,
    line = info.line,
    lineColor = info.lineColor,
    direction = info.direction,
    transferLine = info.hub and info.transferLine or "",
    exitSide = info.exitSide,
    terminus = info.terminus and not (nextTrain and not nextTrain.terminates),
    position = info.position,
  }, okArr and arrivals or nil
end

-- Status text and colour for one arrival
local function arrivalStatus(a, blink)
  if a.atPlatform then
    return "dep " .. clock(a.departsIn), blink and colors.lime or colors.green
  end
  return upperSeconds(a.eta) .. "s", colors.white
end

-- Draw up to max arrivals from row y, stopping before row last
local function drawArrivals(mon, y, last, arrivals, blink)
  if not arrivals or #arrivals == 0 then
    if y <= last then
      row(mon, y, "No trains due", "", colors.gray)
    end
    return
  end
  for i = 1, #arrivals do
    if y > last then
      return
    end
    local a = arrivals[i]
    local status, accent = arrivalStatus(a, blink)
    local label = a.terminal or ""
    if label == "" then
      label = a.direction or ""
    end
    if label == "" then
      label = "Train"
    end
    split(mon, y, label, status, accent)
    y = y + 1
  end
end

-- Full layout for monitors with room for every field
local function drawFull(mon, info, arrivals, blink)
  local _, h = mon.getSize()
  local bar = lineColour(info.lineColor)
  centre(mon, 1, info.line, textOn(bar), bar)
  centre(mon, 2, info.station, colors.white, colors.black)
  local y = 4
  if info.terminus then
    row(mon, y, "This train", "terminates here", colors.orange)
  else
    row(mon, y, "Direction", info.direction, bar == colors.black and colors.white or bar)
  end
  y = y + 1
  if info.transferLine ~= "" then
    row(mon, y, "Change for", info.transferLine, colors.yellow)
    y = y + 1
  end
  if info.exitSide ~= "" then
    row(mon, y, "Doors open", info.exitSide)
    y = y + 1
  end
  local band = footer(mon, h, 3)
  if arrivals then
    drawArrivals(mon, y + 1, band - 1, arrivals, blink)
  end
end

-- Compact layout for short monitors such as a 3x1 wall
local function drawCompact(mon, info, arrivals, blink)
  local _, h = mon.getSize()
  local bar = lineColour(info.lineColor)
  local title = info.station
  if info.line ~= "" then
    title = info.line .. " - " .. title
  end
  centre(mon, 1, title, textOn(bar), bar)
  if h < 2 then
    return
  end
  if info.terminus then
    row(mon, 2, "Terminates here", "", colors.orange)
  else
    row(mon, 2, "Direction", info.direction)
  end
  local band = h + 1
  if h >= 6 then
    band = footer(mon, h, 3)
  elseif h >= 4 then
    band = footer(mon, h, 1)
  end
  if arrivals then
    drawArrivals(mon, 3, band - 1, arrivals, blink)
  end
end

-- Draw the sign on one monitor, picking the layout by height
local function draw(mon, info, arrivals, blink)
  mon.setTextScale(CONFIG.textScale)
  mon.setBackgroundColor(colors.black)
  mon.clear()
  local w, h = mon.getSize()
  if h >= 12 then
    drawFull(mon, info, arrivals, blink)
  else
    drawCompact(mon, info, arrivals, blink)
  end
  mon.setCursorPos(w, h)
end

-- Draw a no-signal notice on one monitor
local function drawNoSignal(mon, channel)
  mon.setTextScale(CONFIG.textScale)
  mon.setBackgroundColor(colors.black)
  mon.clear()
  local _, h = mon.getSize()
  centre(mon, math.max(1, math.floor(h / 2)), "No signal: " .. channel, colors.orange, colors.black)
end

-- Every attached monitor, so one computer can drive several
local function monitors()
  return { peripheral.find("monitor") }
end

-- Paint every monitor, returning a fresh monitor list when one has gone away
local function paintAll(mons, paint)
  for _, mon in ipairs(mons) do
    if not pcall(paint, mon) then
      return monitors()
    end
  end
  return mons
end

-- Open every wireless modem for rednet and report whether any was found
local function openWireless()
  local opened = false
  peripheral.find("modem", function(name, modem)
    if modem.isWireless() then
      rednet.open(name)
      opened = true
    end
    return false
  end)
  return opened
end

-- Tell operators about a fault, when mms-metro's alert API is present
local function alert(message)
  if metro and metro.alert then
    pcall(metro.alert, message)
  end
end

local function checkIn(info, channel)
  if metro and metro.checkIn then
    pcall(metro.checkIn, info and info.position, channel)
  end
end

local function reportLost(channel, first)
  if metro and metro.signalLost then
    pcall(metro.signalLost, channel, first)
  end
end

-- Read a small Lua table saved with writeTable, or nil
local function readTable(path)
  if not fs.exists(path) then
    return nil
  end
  local file = fs.open(path, "r")
  local data = textutils.unserialise(file.readAll())
  file.close()
  return data
end

-- Save a small Lua table, deleting the file when it is nil
local function writeTable(path, data)
  if data == nil then
    if fs.exists(path) then
      fs.delete(path)
    end
    return
  end
  local file = fs.open(path, "w")
  file.write(textutils.serialise(data))
  file.close()
end

-- Show a setup problem, alert operators once for it, then reboot to try again once the world has settled
local function fail(message)
  printError(message)
  if readTable(ALERTED_FILE) ~= message then
    alert("Sign failed to start: " .. message)
    writeTable(ALERTED_FILE, message)
  end
  print("Rebooting in " .. CONFIG.retrySeconds .. "s")
  sleep(CONFIG.retrySeconds)
  os.reboot()
end

-- Reboot once the computer has been up for rebootSeconds, clearing stuck rednet or peripheral state
local function rebootWhenDue()
  if os.clock() >= CONFIG.rebootSeconds then
    os.reboot()
  end
end

-- Local or sender mode, reads a station and optionally broadcasts it
local function runLocal(channel)
  local station = peripheral.find("metro_station")
  if channel then
    if not openWireless() then
      fail("No wireless or ender modem attached")
    end
    if not station then
      fail("Sender needs a station block attached")
    end
  end
  local mons = monitors()
  if not channel and #mons == 0 then
    fail("No monitor attached")
  end
  writeTable(ALERTED_FILE, nil)
  local info, arrivals = readStation(station)
  info = info or CONFIG
  -- Receivers that have acknowledged this sender, by computer id, with when each was last heard
  local receivers = {}
  for _, id in ipairs(readTable(RECEIVERS_FILE) or {}) do
    receivers[id] = os.clock()
  end
  local function saveReceivers()
    local ids = {}
    for id in pairs(receivers) do
      ids[#ids + 1] = id
    end
    writeTable(RECEIVERS_FILE, ids)
  end

  local function dropSilentReceivers()
    for id, heard in pairs(receivers) do
      if os.clock() - heard > CONFIG.alertAfterSeconds then
        alert("Receiver #" .. id .. " on channel " .. channel .. " stopped answering")
        receivers[id] = nil
        saveReceivers()
      end
    end
  end

  local function refresh()
    local fresh, freshArrivals = readStation(station)

    if not fresh then
      station = peripheral.find("metro_station")
      fresh, freshArrivals = readStation(station)
    end

    if not fresh then
      if not station then
        info, arrivals = CONFIG, nil
      end
      return
    end

    info, arrivals = fresh, freshArrivals

    local sent = not channel or rednet.isOpen() and pcall(
      rednet.broadcast,
      { channel = channel, info = info, arrivals = arrivals },
      PROTOCOL
    )

    if sent then
      checkIn(fresh, channel)
    end
  end

  local function refreshLoop()
    while true do
      if channel then
        dropSilentReceivers()
      end

      refresh()

      sleep(CONFIG.refreshSeconds)
    end
  end

  local function drawLoop()
    local timer = os.startTimer(CONFIG.frameSeconds)
    while true do
      mons = paintAll(mons, function(mon)
        draw(mon, info, arrivals, blinkOn())
      end)
      scrollFrame = scrollFrame + 1
      rebootWhenDue()
      repeat
        local event, id, message, protocol = os.pullEvent()
        local redraw = event == "timer" and id == timer
        if redraw then
          timer = os.startTimer(CONFIG.frameSeconds)
        elseif event == "rednet_message" and channel and protocol == PROTOCOL
          and type(message) == "table" and message.ack and message.channel == channel then
          local known = receivers[id] ~= nil
          receivers[id] = os.clock()
          if not known then
            saveReceivers()
          end
        elseif event == "peripheral" or event == "peripheral_detach" or event == "monitor_resize" then
          mons = monitors()
          station = peripheral.find("metro_station")
          if channel then
            openWireless()
          end
          redraw = true
        end
      until redraw
    end
  end

  parallel.waitForAny(refreshLoop, drawLoop)
end

-- Receiver mode, draws the latest broadcast for a channel
local function runShow(channel)
  if not openWireless() then
    fail("No wireless or ender modem attached")
  end
  local mons = monitors()
  if #mons == 0 then
    fail("No monitor attached")
  end
  writeTable(ALERTED_FILE, nil)
  local latest = nil
  local lastHeard = os.clock()
  local lastReport = nil
  local lastCheckIn = -math.huge
  local timer = os.startTimer(CONFIG.frameSeconds)
  while true do
    local fresh = latest and os.clock() - lastHeard <= CONFIG.signalTimeoutSeconds
    if os.clock() - (lastReport or lastHeard) > CONFIG.lostAfterSeconds then
      reportLost(channel, lastReport == nil)
      lastReport = os.clock()
    end
    if os.clock() - lastCheckIn >= CONFIG.refreshSeconds then
      checkIn(latest and latest.info)
      lastCheckIn = os.clock()
    end
    mons = paintAll(mons, function(mon)
      if fresh then
        draw(mon, latest.info, latest.arrivals, blinkOn())
      else
        drawNoSignal(mon, channel)
      end
    end)
    scrollFrame = scrollFrame + 1
    rebootWhenDue()
    repeat
      local event, a, b, c = os.pullEvent()
      local redraw = event == "timer" and a == timer
      if redraw then
        timer = os.startTimer(CONFIG.frameSeconds)
      elseif event == "rednet_message" and c == PROTOCOL and type(b) == "table" and b.channel == channel and b.info then
        latest = b
        lastHeard = os.clock()
        lastReport = nil
        pcall(rednet.send, a, { channel = channel, ack = true }, PROTOCOL)
      elseif event == "peripheral" or event == "peripheral_detach" or event == "monitor_resize" then
        mons = monitors()
        openWireless()
        redraw = true
      end
    until redraw
  end
end

local args = { ... }
if args[1] == "send" or args[1] == "show" or args[1] == nil then
  sleep(CONFIG.settleSeconds)
end
if args[1] == "send" and args[2] then
  runLocal(args[2])
elseif args[1] == "show" and args[2] then
  runShow(args[2])
elseif args[1] == nil then
  runLocal(nil)
else
  print("Usage: metro_sign [send <channel> | show <channel>]")
end
