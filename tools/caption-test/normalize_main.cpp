// Runs the app's own caption converter (app/src/main/cpp/captions.cpp) on stdin, outside Android.
#include "../../app/src/main/cpp/captions.cpp"
#include <iostream>
#include <iterator>

int main() {
    std::string input((std::istreambuf_iterator<char>(std::cin)), std::istreambuf_iterator<char>());
    std::cout << normalize(std::move(input));
}
