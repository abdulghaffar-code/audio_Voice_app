const { getDefaultConfig } = require('expo/metro-config');
const config = getDefaultConfig(__dirname);
config.resolver.blockList = [/[/\\]\.build-tools[/\\].*/, /[/\\]native-android[/\\].*/];
module.exports = config;
